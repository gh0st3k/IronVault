package ghostek.ironvault.notification.dto;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.transaction.TransferCompleted;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

// The data of a transfer event on the stream. The customer ids of the event stay on the server: each side
// already knows who they are
public record TransferNotification(
        Long transferId,
        String fromIban,
        String toIban,
        BigDecimal amount,
        AccountCurrency currency,
        OffsetDateTime completedAt
) {
    public static TransferNotification from(TransferCompleted event) {
        return new TransferNotification(event.transferId(), event.fromIban(), event.toIban(), event.amount(),
                event.currency(), event.completedAt());
    }
}
