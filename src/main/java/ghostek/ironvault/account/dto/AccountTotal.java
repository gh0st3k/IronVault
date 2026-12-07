package ghostek.ironvault.account.dto;

import ghostek.ironvault.account.AccountCurrency;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

// One currency of the bank: how many accounts hold it and how much money they hold. The query builds it
// directly with a constructor expression (select new ...), so no account is loaded
@Schema(description = "The money the bank holds in one currency")
public record AccountTotal(
        @Schema(description = "Currency of the accounts", example = "EUR")
        AccountCurrency currency,
        @Schema(description = "How many active and frozen accounts there are in it", example = "3")
        long accounts,
        @Schema(description = "Their balances added up, two decimals", example = "1250.50")
        BigDecimal total
) {
}
