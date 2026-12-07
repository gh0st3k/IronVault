package ghostek.ironvault.transaction.dto;

import ghostek.ironvault.transaction.Transaction;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

// One account whose balance is not what its newest movement left
@Schema(description = "An account whose balance does not match its ledger")
public record LedgerMismatch(
        @Schema(description = "IBAN of the account", example = "ES8099990001450000000001")
        String iban,

        @Schema(description = "Balance the account has", example = "51.00")
        BigDecimal balance,

        @Schema(description = "balanceAfter of its newest movement: what the balance should be", example = "50.00")
        BigDecimal ledgerBalance,

        @Schema(description = "Id of that newest movement", example = "42")
        Long lastTransactionId
) {

    public static LedgerMismatch from(Transaction newest) {
        return new LedgerMismatch(newest.getAccount().getIban(), newest.getAccount().getBalance(),
                newest.getBalanceAfter(), newest.getId());
    }
}
