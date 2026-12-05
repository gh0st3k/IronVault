package ghostek.ironvault.transaction.dto;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.transaction.Transfer;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record TransferResponse(
        Long id,
        String fromIban,
        String toIban,
        BigDecimal amount,
        AccountCurrency currency,
        String description,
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
