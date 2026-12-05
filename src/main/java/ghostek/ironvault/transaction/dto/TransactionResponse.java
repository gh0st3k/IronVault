package ghostek.ironvault.transaction.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.transaction.Transaction;
import ghostek.ironvault.transaction.TransactionType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

// One movement of the ledger as the client sees it: no account id, no transfer id, only what reads on its own
@Schema(description = "One movement of the ledger")
public record TransactionResponse(
        @Schema(description = "Id of the movement", example = "120")
        Long id,
        @Schema(description = "Kind of movement")
        TransactionType type,
        @Schema(description = "Amount moved, always positive", example = "25.50")
        BigDecimal amount,
        @Schema(description = "Balance of the account right after the movement", example = "340.00")
        BigDecimal balanceAfter,
        @Schema(description = "Currency of the account", example = "EUR")
        AccountCurrency currency,
        @Schema(description = "The other account of a transfer, null for deposits and withdrawals", example = "ES7921000813610123456789")
        String counterpartyIban,
        @Schema(description = "Free text, may be null", example = "Rent March")
        String description,
        @Schema(description = "When the movement was written", example = "2026-12-05T10:15:30Z")
        OffsetDateTime createdAt
) {
    public static TransactionResponse from(Transaction transaction) {
        return new TransactionResponse(
                transaction.getId(),
                transaction.getType(),
                transaction.getAmount(),
                transaction.getBalanceAfter(),
                transaction.getCurrency(),
                transaction.getCounterpartyIban(),
                transaction.getDescription(),
                transaction.getCreatedAt());
    }
}
