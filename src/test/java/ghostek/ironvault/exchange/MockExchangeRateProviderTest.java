package ghostek.ironvault.exchange;

import ghostek.ironvault.account.AccountCurrency;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Plain unit test: no Spring context, the latency and the failure rate go straight to the constructor
class MockExchangeRateProviderTest {

    @Test
    void fetchRates_neverFailing_returnsTheOtherCurrenciesWithFourDecimals() {
        MockExchangeRateProvider provider = new MockExchangeRateProvider(Duration.ZERO, 0.0);

        Map<AccountCurrency, BigDecimal> rates = provider.fetchRates(AccountCurrency.EUR);

        assertThat(rates).containsOnlyKeys(AccountCurrency.USD, AccountCurrency.GBP);
        assertThat(rates.values()).allSatisfy(rate -> assertThat(rate.scale()).isEqualTo(4));
        // The variation is small: the rates stay close to the fixed values
        assertThat(rates.get(AccountCurrency.USD)).isBetween(new BigDecimal("1.07"), new BigDecimal("1.09"));
        assertThat(rates.get(AccountCurrency.GBP)).isBetween(new BigDecimal("0.84"), new BigDecimal("0.86"));
    }

    @Test
    void fetchRates_fromAnotherBase_usesTheSameFixedValues() {
        MockExchangeRateProvider provider = new MockExchangeRateProvider(Duration.ZERO, 0.0);

        Map<AccountCurrency, BigDecimal> rates = provider.fetchRates(AccountCurrency.USD);

        assertThat(rates).containsOnlyKeys(AccountCurrency.EUR, AccountCurrency.GBP);
        // 1 / 1.08 = 0.9259 and 0.85 / 1.08 = 0.7870, give or take the variation
        assertThat(rates.get(AccountCurrency.EUR)).isBetween(new BigDecimal("0.91"), new BigDecimal("0.94"));
        assertThat(rates.get(AccountCurrency.GBP)).isBetween(new BigDecimal("0.77"), new BigDecimal("0.80"));
    }

    @Test
    void fetchRates_alwaysFailing_throwsExchangeProviderException() {
        MockExchangeRateProvider provider = new MockExchangeRateProvider(Duration.ZERO, 1.0);

        assertThatThrownBy(() -> provider.fetchRates(AccountCurrency.EUR))
                .isInstanceOf(ExchangeProviderException.class);
    }
}
