package ghostek.ironvault.exchange;

import ghostek.ironvault.account.AccountCurrency;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

// Stands in for an external HTTP API: it is slow and sometimes fails, so the retries and the cache have
// something to do. The latency and the failure rate come from application properties, so tests can set them
@Component
public class MockExchangeRateProvider implements ExchangeRateProvider {

    // What one euro is worth in each currency. Any other pair is worked out from these two values
    private static final Map<AccountCurrency, BigDecimal> VALUE_OF_ONE_EURO = Map.of(
            AccountCurrency.EUR, BigDecimal.ONE,
            AccountCurrency.USD, new BigDecimal("1.08"),
            AccountCurrency.GBP, new BigDecimal("0.85"));

    // Each answer moves the rates up to half a percent, like a real market between two calls
    private static final double MAX_VARIATION = 0.005;

    private final Duration latency;
    private final double failureRate;

    // @Value reads the property, with the default after the colon when it is not set
    public MockExchangeRateProvider(@Value("${app.exchange.latency:300ms}") Duration latency,
                                    @Value("${app.exchange.failure-rate:0.3}") double failureRate) {
        this.latency = latency;
        this.failureRate = failureRate;
    }

    @Override
    public Map<AccountCurrency, BigDecimal> fetchRates(AccountCurrency base) {
        waitLikeTheNetwork();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        if (random.nextDouble() < failureRate) {
            throw new ExchangeProviderException("The exchange rate provider did not answer");
        }

        // EnumMap keeps the currencies in the order of the enum, so the JSON always lists them the same way
        Map<AccountCurrency, BigDecimal> rates = new EnumMap<>(AccountCurrency.class);
        for (AccountCurrency target : AccountCurrency.values()) {
            if (target == base) {
                continue;
            }
            BigDecimal variation = BigDecimal.valueOf(1 + random.nextDouble(-MAX_VARIATION, MAX_VARIATION));
            BigDecimal rate = VALUE_OF_ONE_EURO.get(target)
                    .multiply(variation)
                    .divide(VALUE_OF_ONE_EURO.get(base), 4, RoundingMode.HALF_EVEN);
            rates.put(target, rate);
        }
        return rates;
    }

    private void waitLikeTheNetwork() {
        try {
            Thread.sleep(latency);
        } catch (InterruptedException e) {
            // Keep the interrupt for whoever asked this thread to stop, and treat it as a failed call
            Thread.currentThread().interrupt();
            throw new ExchangeProviderException("Interrupted while waiting for the exchange rate provider");
        }
    }
}
