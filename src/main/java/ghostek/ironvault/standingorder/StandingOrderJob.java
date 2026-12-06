package ghostek.ironvault.standingorder;

import ghostek.ironvault.transaction.TransferService;
import ghostek.ironvault.transaction.dto.TransferRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

// Pays the standing orders whose day has come, without anyone calling the API (course page 20). Each payment is
// a normal transfer, so balances, ledger, live notification and audit log all happen as for any other transfer
@Slf4j
@Component
@RequiredArgsConstructor
public class StandingOrderJob {

    private final StandingOrderService standingOrderService;
    private final TransferService transferService;

    // @Scheduled with a cron from the properties: every minute for the presentation, where a real bank would run
    // it once a day. The tests turn it off with "-" and call this method themselves.
    // No @Transactional here on purpose: each order gets its own transactions (the transfer, then its result),
    // so one failure never stops or rolls back the others
    @Scheduled(cron = "${app.standing-orders.cron}")
    public void payDueOrders() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        for (DuePayment payment : standingOrderService.findDue(today)) {
            try {
                pay(payment);
            } catch (RuntimeException e) {
                // Only recording the result can land here; the order is due again on the next run, and the same
                // idempotency key makes that run replay the transfer instead of paying twice
                log.error("Standing order {} could not record its run: {}", payment.orderId(), e.getMessage());
            }
        }
    }

    private void pay(DuePayment payment) {
        // One key per order and date: a second run for the same date replays the same transfer
        UUID key = UUID.nameUUIDFromBytes(("standing-order-" + payment.orderId() + "-" + payment.runOn())
                .getBytes(StandardCharsets.UTF_8));
        TransferRequest request = new TransferRequest(payment.fromIban(), payment.toIban(), payment.amount(),
                payment.description());

        RunStatus status;
        try {
            asCustomer(payment.customerId(), () -> transferService.transfer(key, request));
            status = RunStatus.PAID;
        } catch (RuntimeException e) {
            // Insufficient funds, a closed account, an unknown IBAN: the transfer rolled back and moved nothing
            log.warn("Standing order {} was not paid: {}", payment.orderId(), e.getMessage());
            status = RunStatus.FAILED;
        }
        standingOrderService.recordRun(payment.orderId(), payment.runOn(), status);
    }

    // TransferService checks with @PreAuthorize that the caller owns the source account, and @PreAuthorize reads
    // the Authentication of the current thread (course page 28). The scheduler's thread has none, so the payment
    // runs as the order's owner, with the same name (the customer id) and role a token would give. Cleared in
    // finally, so the thread never keeps it for the next order
    private static void asCustomer(long customerId, Runnable call) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(String.valueOf(customerId),
                null, List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));
        SecurityContextHolder.setContext(context);
        try {
            call.run();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
