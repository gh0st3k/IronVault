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
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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

    // Two requests on a cold cache at the same moment: the first calls the provider, the second waits for its
    // answer instead of calling too. The provider is held until both threads have started, so they overlap
    @Test
    void getRates_twoCallsTogetherOnAnEmptyCache_callTheProviderOnce() throws Exception {
        CountDownLatch bothStarted = new CountDownLatch(2);
        when(provider.fetchRates(AccountCurrency.EUR)).thenAnswer(invocation -> {
            bothStarted.await(2, TimeUnit.SECONDS);
            // Give the second thread time to reach the cache while the first is still inside the provider
            Thread.sleep(300);
            return Map.of(AccountCurrency.USD, new BigDecimal("1.0812"));
        });

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Callable<ExchangeRatesResponse> call = () -> {
                bothStarted.countDown();
                return service.getRates(AccountCurrency.EUR);
            };
            Future<ExchangeRatesResponse> first = pool.submit(call);
            Future<ExchangeRatesResponse> second = pool.submit(call);

            assertThat(second.get(5, TimeUnit.SECONDS)).isEqualTo(first.get(5, TimeUnit.SECONDS));
        }
        verify(provider, times(1)).fetchRates(AccountCurrency.EUR);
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
