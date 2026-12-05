package ghostek.ironvault.transaction.dto;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.transaction.Transaction;
import ghostek.ironvault.transaction.TransactionType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

// One movement of the ledger as the client sees it: no account id, no transfer id, only what reads on its own
public record TransactionResponse(
        Long id,
        TransactionType type,
        BigDecimal amount,
        BigDecimal balanceAfter,
        AccountCurrency currency,
        String counterpartyIban,
        String description,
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
