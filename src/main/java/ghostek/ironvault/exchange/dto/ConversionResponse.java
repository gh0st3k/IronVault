package ghostek.ironvault.exchange.dto;

import ghostek.ironvault.account.AccountCurrency;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Schema(description = "An amount converted from one currency to another with the bank's rate and rounding")
public record ConversionResponse(
        @Schema(description = "Currency of the amount", example = "EUR")
        AccountCurrency from,
        @Schema(description = "Currency it is converted to", example = "USD")
        AccountCurrency to,
        @Schema(description = "The amount, as sent", example = "100.00")
        BigDecimal amount,
        @Schema(description = "What one unit of from buys of to, four decimals", example = "1.0812")
        BigDecimal rate,
        @Schema(description = "amount times rate, rounded to two decimals half to even", example = "108.12")
        BigDecimal converted,
        @Schema(description = "When the rate was fetched, in UTC; null when nothing was converted", example = "2026-12-07T09:30:00Z")
        OffsetDateTime fetchedAt
) {
}
