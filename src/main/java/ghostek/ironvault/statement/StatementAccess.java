package ghostek.ironvault.statement;

import ghostek.ironvault.account.AccountAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

// The owner of a statement is the owner of its account, which is not in the URL, so @PreAuthorize asks this
// bean: "@statementAccess.isOwner(#id, authentication)"
@Component("statementAccess")
@RequiredArgsConstructor
public class StatementAccess {

    private final StatementRepository statementRepository;

    // One exists query that follows statement -> account -> customer. An unknown statement is simply not owned
    // (403), so the answer does not tell which ids exist
    public boolean isOwner(Long statementId, Authentication authentication) {
        Long customerId = AccountAccess.customerIdOf(authentication);
        if (customerId == null || statementId == null) {
            return false;
        }
        return statementRepository.existsByIdAndAccountCustomerId(statementId, customerId);
    }
}
