package ghostek.ironvault.exchange;

import com.jayway.jsonpath.JsonPath;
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
import java.time.OffsetDateTime;
import java.util.Map;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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

    // HTTP's own cache (course page 22): the answer carries a version, and Spring Security would write no-store
    // on it if the controller set no Cache-Control of its own, so this also checks ours reaches the client
    @Test
    void getRates_firstRequest_returnsAnETagAndAPrivateNoCacheControl() throws Exception {
        when(provider.fetchRates(AccountCurrency.EUR)).thenReturn(EUR_RATES);

        mockMvc.perform(get("/api/exchange-rates").param("base", "EUR").with(asCustomer(ANY_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(header().exists("ETag"))
                .andExpect(header().string("Cache-Control", containsString("no-cache")))
                .andExpect(header().string("Cache-Control", containsString("private")));
    }

    @Test
    void getRates_withTheCurrentETag_returns304WithoutBody() throws Exception {
        when(provider.fetchRates(AccountCurrency.EUR)).thenReturn(EUR_RATES);
        String etag = currentETag();

        mockMvc.perform(get("/api/exchange-rates").param("base", "EUR").header("If-None-Match", etag)
                        .with(asCustomer(ANY_CUSTOMER)))
                .andExpect(status().isNotModified())
                .andExpect(content().string(""));
    }

    @Test
    void getRates_withAnotherETag_returns200WithTheRates() throws Exception {
        when(provider.fetchRates(AccountCurrency.EUR)).thenReturn(EUR_RATES);

        mockMvc.perform(get("/api/exchange-rates").param("base", "EUR").header("If-None-Match", "\"1\"")
                        .with(asCustomer(ANY_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rates.USD").value(1.0812));
    }

    // New rates in the server's cache are a new version: the old ETag no longer matches
    @Test
    void getRates_afterTheCacheIsEmptied_hasAnotherETag() throws Exception {
        when(provider.fetchRates(AccountCurrency.EUR)).thenReturn(EUR_RATES);
        String first = currentETag();

        // The version is the fetch time in milliseconds: wait so the next fetch cannot fall in the same one
        Thread.sleep(5);
        emptyTheCache();
        String second = currentETag();

        assertThat(second).isNotEqualTo(first);
        mockMvc.perform(get("/api/exchange-rates").param("base", "EUR").header("If-None-Match", first)
                        .with(asCustomer(ANY_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(header().string("ETag", second));
    }

    // @CacheEvict empties the cache, so the next request asks the provider again and gets new rates
    @Test
    void forgetRates_asAdmin_returns204AndTheNextRequestFetchesAgain() throws Exception {
        when(provider.fetchRates(AccountCurrency.EUR)).thenReturn(EUR_RATES);
        OffsetDateTime first = fetchedAt();
        assertThat(fetchedAt()).isEqualTo(first);
        // The next fetch must not fall in the same instant as the first
        Thread.sleep(5);

        mockMvc.perform(delete("/api/exchange-rates").with(asAdmin()))
                .andExpect(status().isNoContent());

        assertThat(fetchedAt()).isAfter(first);
        verify(provider, times(2)).fetchRates(AccountCurrency.EUR);
    }

    @Test
    void forgetRates_asCustomer_returns403AndKeepsTheRates() throws Exception {
        when(provider.fetchRates(AccountCurrency.EUR)).thenReturn(EUR_RATES);
        OffsetDateTime first = fetchedAt();

        mockMvc.perform(delete("/api/exchange-rates").with(asCustomer(ANY_CUSTOMER)))
                .andExpect(status().isForbidden());

        assertThat(fetchedAt()).isEqualTo(first);
        verify(provider, times(1)).fetchRates(AccountCurrency.EUR);
    }

    @Test
    void forgetRates_twice_returns204BothTimes() throws Exception {
        mockMvc.perform(delete("/api/exchange-rates").with(asAdmin()))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/exchange-rates").with(asAdmin()))
                .andExpect(status().isNoContent());
    }

    @Test
    void forgetRates_withoutToken_returns401() throws Exception {
        mockMvc.perform(delete("/api/exchange-rates"))
                .andExpect(status().isUnauthorized());
    }

    private OffsetDateTime fetchedAt() throws Exception {
        String body = mockMvc.perform(get("/api/exchange-rates").param("base", "EUR").with(asCustomer(ANY_CUSTOMER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return OffsetDateTime.parse(JsonPath.read(body, "$.fetchedAt"));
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

    private String currentETag() throws Exception {
        return mockMvc.perform(get("/api/exchange-rates").param("base", "EUR").with(asCustomer(ANY_CUSTOMER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getHeader("ETag");
    }

    @Test
    void getRates_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/exchange-rates").param("base", "EUR"))
                .andExpect(status().isUnauthorized());
    }
}
