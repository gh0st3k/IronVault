package ghostek.ironvault.exchange.dto;

import ghostek.ironvault.account.AccountCurrency;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;

// fetchedAt is when the provider answered: a cached answer keeps the time of the call that filled the cache
public record ExchangeRatesResponse(
        AccountCurrency base,
        Map<AccountCurrency, BigDecimal> rates,
        OffsetDateTime fetchedAt
) {
}
