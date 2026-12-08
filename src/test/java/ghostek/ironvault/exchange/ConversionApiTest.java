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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.Map;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// GET /api/exchange-rates/conversion with the real cache; only the rate provider is a mock (#237)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ConversionApiTest {

    // Any id will do: the conversion reads no customer, it only needs a logged-in user
    private static final long ANY_CUSTOMER = 1L;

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
    void convert_eurToUsd_multipliesByTheRate() throws Exception {
        when(provider.fetchRates(AccountCurrency.EUR))
                .thenReturn(Map.of(AccountCurrency.USD, new BigDecimal("1.0812"),
                        AccountCurrency.GBP, new BigDecimal("0.8534")));

        convert("EUR", "USD", "100.00")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.from").value("EUR"))
                .andExpect(jsonPath("$.to").value("USD"))
                .andExpect(jsonPath("$.amount").value(100.00))
                .andExpect(jsonPath("$.rate").value(1.0812))
                .andExpect(jsonPath("$.converted").value(108.12))
                .andExpect(jsonPath("$.fetchedAt").isNotEmpty());
    }

    // 50.00 × 0.9249 = 46.245: HALF_EVEN gives 46.24, HALF_UP would give 46.25
    @Test
    void convert_aHalfCent_roundsHalfToEven() throws Exception {
        when(provider.fetchRates(AccountCurrency.USD))
                .thenReturn(Map.of(AccountCurrency.EUR, new BigDecimal("0.9249"),
                        AccountCurrency.GBP, new BigDecimal("0.7890")));

        convert("USD", "EUR", "50.00")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.converted").value(46.24));
    }

    // The conversion calls the cached getRates from another bean, so the second one is answered by the cache
    @Test
    void convert_twiceFromTheSameCurrency_asksTheProviderOnce() throws Exception {
        when(provider.fetchRates(AccountCurrency.EUR))
                .thenReturn(Map.of(AccountCurrency.USD, new BigDecimal("1.0812"),
                        AccountCurrency.GBP, new BigDecimal("0.8534")));

        convert("EUR", "USD", "100.00").andExpect(status().isOk());
        convert("EUR", "GBP", "10.00").andExpect(status().isOk());

        verify(provider, times(1)).fetchRates(AccountCurrency.EUR);
    }

    @Test
    void convert_sameCurrency_isTheAmountWithoutAskingForRates() throws Exception {
        convert("EUR", "EUR", "20.00")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rate").value(1.0))
                .andExpect(jsonPath("$.converted").value(20.00))
                .andExpect(jsonPath("$.fetchedAt").value(nullValue()));
        verify(provider, never()).fetchRates(any());
    }

    @Test
    void convert_amountNotPositiveOrWithThreeDecimals_returns400() throws Exception {
        for (String amount : new String[]{"0", "-5", "1.005"}) {
            convert("EUR", "USD", amount)
                    .andExpect(status().isBadRequest());
        }
        verify(provider, never()).fetchRates(any());
    }

    // A huge amount cost the server real CPU and memory (#348): 1e100000 came back as a 100 KB body and
    // 1e2147483647 as a 500. At most 17 integer digits and 2 decimals, as NUMERIC(19,2)
    @Test
    void convert_amountTooBigOrWithTooManyDecimals_returns400ProblemWithoutAskingForRates() throws Exception {
        for (String amount : new String[]{"1e100000", "1e2147483647", "0.001", "100000000000000000"}) {
            convert("EUR", "USD", amount)
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(jsonPath("$.detail").value(startsWith("Amount must")));
        }
        verify(provider, never()).fetchRates(any());
    }

    @Test
    void convert_largestAmountAndAnOrdinaryOne_return200() throws Exception {
        when(provider.fetchRates(AccountCurrency.EUR))
                .thenReturn(Map.of(AccountCurrency.USD, new BigDecimal("1.0812"),
                        AccountCurrency.GBP, new BigDecimal("0.8534")));

        convert("EUR", "USD", "99999999999999999.99").andExpect(status().isOk());
        convert("EUR", "USD", "100.50")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(100.50));
    }

    @Test
    void convert_missingOrMalformedParameters_return400() throws Exception {
        mockMvc.perform(get("/api/exchange-rates/conversion")
                        .param("from", "EUR").param("to", "USD")
                        .with(asCustomer(ANY_CUSTOMER)))
                .andExpect(status().isBadRequest());
        convert("EUR", "USD", "abc").andExpect(status().isBadRequest());
        convert("EUR", "JPY", "10.00").andExpect(status().isBadRequest());
    }

    @Test
    void convert_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/exchange-rates/conversion")
                        .param("from", "EUR").param("to", "USD").param("amount", "10.00"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void convert_providerDown_returns503WithRetryAfter() throws Exception {
        when(provider.fetchRates(any())).thenThrow(new ExchangeProviderException("down"));

        convert("USD", "EUR", "10.00")
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().exists("Retry-After"));
    }

    private ResultActions convert(String from, String to, String amount) throws Exception {
        return mockMvc.perform(get("/api/exchange-rates/conversion")
                .param("from", from)
                .param("to", to)
                .param("amount", amount)
                .with(asCustomer(ANY_CUSTOMER)));
    }
}
