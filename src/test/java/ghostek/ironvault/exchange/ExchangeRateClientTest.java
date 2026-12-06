package ghostek.ironvault.exchange;

import ghostek.ironvault.account.AccountCurrency;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// A small Spring context with only the resilience config and the client: @Retryable works through a Spring
// proxy, so a plain "new ExchangeRateClient(...)" would never retry. No database is needed
@SpringJUnitConfig({ResilienceConfig.class, ExchangeRateClient.class})
class ExchangeRateClientTest {

    private static final Map<AccountCurrency, BigDecimal> RATES =
            Map.of(AccountCurrency.USD, new BigDecimal("1.0800"), AccountCurrency.GBP, new BigDecimal("0.8500"));

    // @MockitoBean puts a Mockito mock in the context in place of the real provider, so each test decides
    // when it fails
    @MockitoBean
    private ExchangeRateProvider provider;

    @Autowired
    private ExchangeRateClient client;

    @Test
    void fetchRates_providerFailsTwiceThenAnswers_returnsTheRatesAfterThreeCalls() {
        when(provider.fetchRates(AccountCurrency.EUR))
                .thenThrow(new ExchangeProviderException("down"))
                .thenThrow(new ExchangeProviderException("down"))
                .thenReturn(RATES);

        assertThat(client.fetchRates(AccountCurrency.EUR)).isEqualTo(RATES);
        verify(provider, times(3)).fetchRates(AccountCurrency.EUR);
    }

    @Test
    void fetchRates_providerAlwaysFails_throwsAfterTheFirstCallAndThreeRetries() {
        when(provider.fetchRates(AccountCurrency.EUR)).thenThrow(new ExchangeProviderException("down"));

        assertThatThrownBy(() -> client.fetchRates(AccountCurrency.EUR))
                .isInstanceOf(ExchangeProviderException.class);
        verify(provider, times(4)).fetchRates(AccountCurrency.EUR);
    }

    // Only the provider's temporary failure is retried: any other error would fail the same way again
    @Test
    void fetchRates_otherError_isNotRetried() {
        when(provider.fetchRates(AccountCurrency.EUR)).thenThrow(new IllegalStateException("bug"));

        assertThatThrownBy(() -> client.fetchRates(AccountCurrency.EUR))
                .isInstanceOf(IllegalStateException.class);
        verify(provider, times(1)).fetchRates(AccountCurrency.EUR);
    }
}
