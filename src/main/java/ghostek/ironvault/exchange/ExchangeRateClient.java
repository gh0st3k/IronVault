package ghostek.ironvault.exchange;

import ghostek.ironvault.account.AccountCurrency;
import lombok.RequiredArgsConstructor;
import org.springframework.resilience.annotation.ConcurrencyLimit;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;

// Calls the provider and protects us from it. Its own bean on purpose: @Retryable and @ConcurrencyLimit
// work through a Spring proxy, so they only apply when another bean calls this method
@Component
@RequiredArgsConstructor
public class ExchangeRateClient {

    private final ExchangeRateProvider provider;

    // @ConcurrencyLimit(5): at most five calls to the provider at the same time; a sixth thread would wait for a
    // free place instead of piling more load on a slow service. Today it is never reached: the only caller is
    // ExchangeRateService.getRates, @Cacheable(sync = true) per base, so at most one call per currency runs at
    // once, three in all. It stays as a guard for a future caller.
    // @Retryable: when the provider fails, wait and call again, up to 3 retries (4 calls in all). Each wait
    // doubles (200 ms, 400 ms, 800 ms) and jitter moves it a little, so many clients do not retry at once.
    // Only the provider's failure is retried; any other exception would fail the same way again
    @ConcurrencyLimit(5)
    @Retryable(
            includes = ExchangeProviderException.class,
            maxRetries = 3,
            delay = 200,
            multiplier = 2.0,
            jitter = 50)
    public Map<AccountCurrency, BigDecimal> fetchRates(AccountCurrency base) {
        return provider.fetchRates(base);
    }
}
