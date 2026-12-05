package ghostek.ironvault.transaction;

import ghostek.ironvault.account.AccountCurrency;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

// Announced once per completed transfer (course page 24). Published inside the transfer's transaction;
// listeners use @TransactionalEventListener(phase = AFTER_COMMIT), so a transfer that rolls back announces
// nothing. A record: immutable, and it carries everything a listener needs without loading entities.
// This is the contract with notifications and the audit log: change it only through the lead
public record TransferCompleted(
        Long transferId,
        String fromIban,
        String toIban,
        Long fromCustomerId,
        Long toCustomerId,
        BigDecimal amount,
        AccountCurrency currency,
        OffsetDateTime completedAt
) {
}
