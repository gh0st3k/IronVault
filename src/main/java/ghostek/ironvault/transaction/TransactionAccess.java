package ghostek.ironvault.transaction;

import ghostek.ironvault.account.AccountAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

// The rule for reading a movement, used from @PreAuthorize as @transactionAccess: its account must be the
// caller's. Like AccountAccess and CardAccess: one exists query, and an unknown id is simply not owned
@Component("transactionAccess")
@RequiredArgsConstructor
public class TransactionAccess {

    private final TransactionRepository transactionRepository;

    public boolean isOwner(Long transactionId, Authentication authentication) {
        Long customerId = AccountAccess.customerIdOf(authentication);
        if (customerId == null || transactionId == null) {
            return false;
        }
        return transactionRepository.existsByIdAndAccountCustomerId(transactionId, customerId);
    }
}
