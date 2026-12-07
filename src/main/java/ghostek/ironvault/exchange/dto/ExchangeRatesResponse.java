package ghostek.ironvault.exchange.dto;

import ghostek.ironvault.account.AccountCurrency;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;

// fetchedAt is when the provider answered: a cached answer keeps the time of the call that filled the cache
@Schema(description = "What one unit of the base currency buys of each of the others")
public record ExchangeRatesResponse(
        @Schema(description = "Currency the rates convert from", example = "EUR")
        AccountCurrency base,
        @Schema(description = "Rate per currency, four decimals")
        Map<AccountCurrency, BigDecimal> rates,
        @Schema(description = "When the provider was asked, in UTC", example = "2026-12-07T09:30:00Z")
        OffsetDateTime fetchedAt
) {
}
