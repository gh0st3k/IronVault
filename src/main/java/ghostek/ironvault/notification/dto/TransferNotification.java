package ghostek.ironvault.notification.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.transaction.TransferCompleted;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

// The data of a transfer event on the stream. The customer ids of the event stay on the server: each side
// already knows who they are
@Schema(description = "Data of a transfer event on the stream")
public record TransferNotification(
        @Schema(description = "Id of the transfer", example = "15")
        Long transferId,
        @Schema(description = "Source account", example = "ES9121000418450200051332")
        String fromIban,
        @Schema(description = "Destination account", example = "ES7921000813610123456789")
        String toIban,
        @Schema(description = "Amount moved", example = "25.50")
        BigDecimal amount,
        @Schema(description = "Currency of both accounts", example = "EUR")
        AccountCurrency currency,
        @Schema(description = "When the transfer was made", example = "2026-12-05T10:15:30Z")
        OffsetDateTime completedAt
) {
    public static TransferNotification from(TransferCompleted event) {
        return new TransferNotification(event.transferId(), event.fromIban(), event.toIban(), event.amount(),
                event.currency(), event.completedAt());
    }
}
