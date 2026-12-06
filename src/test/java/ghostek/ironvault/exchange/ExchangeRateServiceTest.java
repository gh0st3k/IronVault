package ghostek.ironvault.exchange;

import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.exchange.dto.ExchangeRatesResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// The whole application, so the cache is the real Caffeine one configured in application.properties
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ExchangeRateServiceTest {

    @MockitoBean
    private ExchangeRateProvider provider;

    @Autowired
    private ExchangeRateService service;

    @Autowired
    private CacheManager cacheManager;

    // The cache outlives each test inside the shared context: empty it so every test starts cold
    @BeforeEach
    void emptyTheCache() {
        cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).clear());
    }

    @Test
    void getRates_twiceForTheSameBase_callsTheProviderOnce() {
        when(provider.fetchRates(AccountCurrency.EUR))
                .thenReturn(Map.of(AccountCurrency.USD, new BigDecimal("1.0812")));

        ExchangeRatesResponse first = service.getRates(AccountCurrency.EUR);
        ExchangeRatesResponse second = service.getRates(AccountCurrency.EUR);

        verify(provider, times(1)).fetchRates(AccountCurrency.EUR);
        // The second answer is the cached one, with the time of the first fetch
        assertThat(second).isEqualTo(first);
        assertThat(first.base()).isEqualTo(AccountCurrency.EUR);
        assertThat(first.rates()).containsEntry(AccountCurrency.USD, new BigDecimal("1.0812"));
        assertThat(first.fetchedAt()).isNotNull();
    }

    // Spring Boot picked Caffeine, not the default map, which could never expire the rates
    @Test
    void cacheManager_isCaffeine() {
        assertThat(cacheManager).isInstanceOf(CaffeineCacheManager.class);
    }

    @Test
    void getRates_differentBases_callsTheProviderForEach() {
        when(provider.fetchRates(AccountCurrency.EUR))
                .thenReturn(Map.of(AccountCurrency.USD, new BigDecimal("1.0812")));
        when(provider.fetchRates(AccountCurrency.USD))
                .thenReturn(Map.of(AccountCurrency.EUR, new BigDecimal("0.9249")));

        service.getRates(AccountCurrency.EUR);
        service.getRates(AccountCurrency.USD);

        verify(provider, times(1)).fetchRates(AccountCurrency.EUR);
        verify(provider, times(1)).fetchRates(AccountCurrency.USD);
    }
}
