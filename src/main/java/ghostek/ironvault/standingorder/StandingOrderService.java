package ghostek.ironvault.standingorder;

import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountClosed;
import ghostek.ironvault.account.AccountService;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.account.Iban;
import ghostek.ironvault.common.exception.BusinessRuleException;
import ghostek.ironvault.common.exception.InvalidInputException;
import ghostek.ironvault.common.exception.ResourceNotFoundException;
import ghostek.ironvault.standingorder.dto.StandingOrderRequest;
import ghostek.ironvault.standingorder.dto.StandingOrderResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Service
@RequiredArgsConstructor
public class StandingOrderService {

    private final StandingOrderRepository standingOrderRepository;
    // Accounts belong to another module: we ask its service for the entity, never its repository
    private final AccountService accountService;

    // Only the owner sets up payments from an account, as only the owner moves its money (#55). The checks
    // on the destination are the ones a transfer makes, so an order that would always fail is refused now
    @Transactional
    @PreAuthorize("@accountAccess.isOwner(#iban, authentication)")
    public StandingOrderResponse create(String iban, StandingOrderRequest request) {
        Account account = accountService.getEntityByIban(iban);
        String toIban = Iban.normalize(request.toIban());
        if (!Iban.isValid(toIban)) {
            throw new InvalidInputException("Destination IBAN " + toIban + " is not valid");
        }
        if (account.getIban().equals(toIban)) {
            throw new InvalidInputException("An account cannot pay a standing order to itself");
        }
        if (account.getStatus() == AccountStatus.CLOSED) {
            throw new BusinessRuleException("Account " + account.getIban() + " is closed");
        }

        StandingOrder order = new StandingOrder();
        order.setAccount(account);
        order.setToIban(toIban);
        // Two decimals, like the column; setScale without rounding is safe after @Digits
        order.setAmount(request.amount().setScale(2));
        order.setDescription(StringUtils.hasText(request.description()) ? request.description().strip() : null);
        order.setDayOfMonth(request.dayOfMonth());
        order.setNextRunOn(firstRunOn(request.dayOfMonth(), LocalDate.now(ZoneOffset.UTC)));
        // createdAt is set by @CreationTimestamp
        return StandingOrderResponse.from(standingOrderRepository.save(order));
    }

    // The active orders, oldest first; [] when there are none. Owner or admin, like reading the account
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN') or @accountAccess.isOwner(#iban, authentication)")
    public List<StandingOrderResponse> listByAccount(String iban) {
        Account account = accountService.getEntityByIban(iban);
        return standingOrderRepository.findByAccountIdAndCancelledAtIsNullOrderByIdAsc(account.getId()).stream()
                .map(StandingOrderResponse::from)
                .toList();
    }

    // Cancelling keeps the row, so the last run stays visible. Already cancelled: nothing changes and the
    // answer is the same, so repeating the DELETE is safe
    @Transactional
    @PreAuthorize("hasRole('ADMIN') or @standingOrderAccess.isOwner(#id, authentication)")
    public void cancel(Long id) {
        StandingOrder order = standingOrderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Standing order " + id + " not found"));
        if (!order.isCancelled()) {
            // No save(): the order is managed, so Hibernate writes the change when the transaction commits
            order.setCancelledAt(OffsetDateTime.now(ZoneOffset.UTC));
        }
    }

    // @EventListener: Spring calls this when an AccountClosed is published. It is synchronous, so it runs
    // inside the transaction that closes the account (course page 24): both commit or neither does. Only the
    // orders that pay from the account are cancelled; the query skips those already cancelled, so they keep
    // their date. An order paying into it may come from any bank and is left alone
    @EventListener
    public void cancelOrdersOfClosedAccount(AccountClosed event) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        standingOrderRepository.findByAccountIdAndCancelledAtIsNullOrderByIdAsc(event.accountId())
                .forEach(order -> order.setCancelledAt(now));
    }

    // The two methods below are for StandingOrderJob only. No @PreAuthorize: the job runs on the scheduler's
    // thread with no logged-in user, and no controller calls them

    // The active orders whose day has come, oldest first
    @Transactional(readOnly = true)
    public List<DuePayment> findDue(LocalDate today) {
        return standingOrderRepository.findByCancelledAtIsNullAndNextRunOnLessThanEqualOrderByIdAsc(today).stream()
                .map(DuePayment::from)
                .toList();
    }

    // Writes how the run went and moves the order one month on, keeping its day. A failed payment is not
    // retried: it waits for the next month, as the spec says
    @Transactional
    public void recordRun(Long orderId, LocalDate runOn, RunStatus status) {
        StandingOrder order = standingOrderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Standing order " + orderId + " not found"));
        order.setLastRunOn(runOn);
        order.setLastStatus(status);
        order.setNextRunOn(runOn.plusMonths(1).withDayOfMonth(order.getDayOfMonth()));
    }

    // The first date on or after today whose day is dayOfMonth: today itself when the day matches.
    // dayOfMonth is at most 28, so withDayOfMonth never fails
    static LocalDate firstRunOn(int dayOfMonth, LocalDate today) {
        return today.getDayOfMonth() <= dayOfMonth
                ? today.withDayOfMonth(dayOfMonth)
                : today.plusMonths(1).withDayOfMonth(dayOfMonth);
    }
}
