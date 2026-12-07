package ghostek.ironvault.standingorder;

import ghostek.ironvault.transaction.TransferService;
import ghostek.ironvault.transaction.dto.TransferRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

// Makes the transfer of one standing order. Its own bean on purpose: @Retryable works through a Spring proxy,
// so it only applies when another bean (the job) calls this method, never from inside the job itself
@Component
@RequiredArgsConstructor
public class StandingOrderPayer {

    private final TransferService transferService;

    // @Retryable (course page 29): when the owner moves money from the same account at that moment, the
    // account's @Version lets only one of the two commit and ours fails with a ConcurrencyFailureException.
    // That is transient, so we wait 100 ms and try again, at most 2 retries (3 calls). It is safe: the failed
    // transfer rolled back, and the same key never pays twice. Only that exception: insufficient funds or a
    // closed account would fail the same way again, so those end the run at once
    @Retryable(includes = ConcurrencyFailureException.class, maxRetries = 2, delay = 100)
    public void transfer(long customerId, UUID key, TransferRequest request) {
        asCustomer(customerId, () -> transferService.transfer(key, request));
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
