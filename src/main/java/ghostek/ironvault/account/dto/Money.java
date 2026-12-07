package ghostek.ironvault.account.dto;

import ghostek.ironvault.account.AccountCurrency;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;

// An amount together with its currency: in version 2.0 of the API an amount never travels without it
@Schema(description = "An amount with its currency")
public record Money(
        @Schema(description = "Amount, two decimals", example = "1250.00") BigDecimal amount,
        @Schema(description = "Currency of the amount", example = "EUR") AccountCurrency currency) {
}
