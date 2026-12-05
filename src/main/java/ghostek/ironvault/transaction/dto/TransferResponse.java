package ghostek.ironvault.transaction.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.transaction.Transfer;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Schema(description = "A transfer that was made")
public record TransferResponse(
        @Schema(description = "Id of the transfer", example = "15")
        Long id,
        @Schema(description = "Source account", example = "ES9121000418450200051332")
        String fromIban,
        @Schema(description = "Destination account", example = "ES7921000813610123456789")
        String toIban,
        @Schema(description = "Amount moved", example = "25.50")
        BigDecimal amount,
        @Schema(description = "Currency of both accounts", example = "EUR")
        AccountCurrency currency,
        @Schema(description = "Free text, may be null", example = "Dinner")
        String description,
        @Schema(description = "When the transfer was made", example = "2026-12-05T10:15:30Z")
        OffsetDateTime createdAt
) {
    public static TransferResponse from(Transfer transfer) {
        return new TransferResponse(
                transfer.getId(),
                transfer.getFromAccount().getIban(),
                transfer.getToAccount().getIban(),
                transfer.getAmount(),
                transfer.getCurrency(),
                transfer.getDescription(),
                transfer.getCreatedAt());
    }
}
