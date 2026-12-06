package ghostek.ironvault.exchange;

import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountCurrency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.Map;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The endpoint with the real retries and cache; only the provider is a mock, so each test decides when it fails
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ExchangeRateApiTest {

    // Any logged-in user may read the rates: the customer id in the token does not matter here
    private static final long ANY_CUSTOMER = 1L;

    private static final Map<AccountCurrency, BigDecimal> EUR_RATES = Map.of(
            AccountCurrency.USD, new BigDecimal("1.0812"),
            AccountCurrency.GBP, new BigDecimal("0.8534"));

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CacheManager cacheManager;

    @MockitoBean
    private ExchangeRateProvider provider;

    @BeforeEach
    void emptyTheCache() {
        cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).clear());
    }

    @Test
    void getRates_validBase_returns200WithTheRatesOfTheOtherCurrencies() throws Exception {
        when(provider.fetchRates(AccountCurrency.EUR)).thenReturn(EUR_RATES);

        mockMvc.perform(get("/api/exchange-rates").param("base", "EUR").with(asCustomer(ANY_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.base").value("EUR"))
                .andExpect(jsonPath("$.rates.USD").value(1.0812))
                .andExpect(jsonPath("$.rates.GBP").value(0.8534))
                .andExpect(jsonPath("$.rates.EUR").doesNotExist())
                .andExpect(jsonPath("$.fetchedAt").isNotEmpty());
    }

    @Test
    void getRates_providerFailsTwiceThenAnswers_returns200AfterThreeCalls() throws Exception {
        when(provider.fetchRates(AccountCurrency.EUR))
                .thenThrow(new ExchangeProviderException("down"))
                .thenThrow(new ExchangeProviderException("down"))
                .thenReturn(EUR_RATES);

        mockMvc.perform(get("/api/exchange-rates").param("base", "EUR").with(asCustomer(ANY_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rates.USD").value(1.0812));
        verify(provider, times(3)).fetchRates(AccountCurrency.EUR);
    }

    // Still failing after the three retries: 503, and Retry-After tells the client when to ask again
    @Test
    void getRates_providerAlwaysFails_returns503WithRetryAfter() throws Exception {
        when(provider.fetchRates(AccountCurrency.EUR)).thenThrow(new ExchangeProviderException("down"));

        mockMvc.perform(get("/api/exchange-rates").param("base", "EUR").with(asCustomer(ANY_CUSTOMER)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "30"))
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.detail").value("Exchange rates are not available right now"));
        verify(provider, times(4)).fetchRates(AccountCurrency.EUR);
    }

    @Test
    void getRates_twiceWithinAMinute_callsTheProviderOnce() throws Exception {
        when(provider.fetchRates(AccountCurrency.EUR)).thenReturn(EUR_RATES);

        mockMvc.perform(get("/api/exchange-rates").param("base", "EUR").with(asCustomer(ANY_CUSTOMER)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/exchange-rates").param("base", "EUR").with(asCustomer(ANY_CUSTOMER)))
                .andExpect(status().isOk());

        verify(provider, times(1)).fetchRates(AccountCurrency.EUR);
    }

    @Test
    void getRates_unknownBase_returns400() throws Exception {
        mockMvc.perform(get("/api/exchange-rates").param("base", "JPY").with(asCustomer(ANY_CUSTOMER)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        verify(provider, never()).fetchRates(any());
    }

    @Test
    void getRates_missingBase_returns400() throws Exception {
        mockMvc.perform(get("/api/exchange-rates").with(asCustomer(ANY_CUSTOMER)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void getRates_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/exchange-rates").param("base", "EUR"))
                .andExpect(status().isUnauthorized());
    }
}
