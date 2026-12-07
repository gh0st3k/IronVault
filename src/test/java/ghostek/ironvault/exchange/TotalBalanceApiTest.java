package ghostek.ironvault.exchange;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.transaction.TransactionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// A customer's total in one currency, with real accounts and cache; only the rate provider is a mock
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TotalBalanceApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private AccountRepository accountRepository;

    @MockitoBean
    private ExchangeRateProvider provider;

    @BeforeEach
    void emptyTheCache() {
        cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).clear());
    }

    @AfterEach
    void deleteAll() {
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void total_twoAccountsInTheTargetCurrency_isTheirSumWithoutAskingForRates() throws Exception {
        long ana = registerCustomer();
        deposit(ana, openAccount(ana, "EUR"), "100.25");
        deposit(ana, openAccount(ana, "EUR"), "50.50");

        total(asCustomer(ana), ana, "EUR")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.total").value(150.75))
                .andExpect(jsonPath("$.accounts").value(2))
                .andExpect(jsonPath("$.fetchedAt").isEmpty());
        verify(provider, never()).fetchRates(any());
    }

    // 100.00 + 50.00 × 0.9249 = 146.245, rounded once at the end with HALF_EVEN: 146.24 (HALF_UP would say 146.25)
    @Test
    void total_eurAndUsdAccounts_convertsWithTheRateAndRoundsOnce() throws Exception {
        when(provider.fetchRates(AccountCurrency.USD))
                .thenReturn(Map.of(AccountCurrency.EUR, new BigDecimal("0.9249"),
                        AccountCurrency.GBP, new BigDecimal("0.7890")));
        long ana = registerCustomer();
        deposit(ana, openAccount(ana, "EUR"), "100.00");
        deposit(ana, openAccount(ana, "USD"), "50.00");

        total(asCustomer(ana), ana, "EUR")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(146.24))
                .andExpect(jsonPath("$.accounts").value(2))
                .andExpect(jsonPath("$.fetchedAt").isNotEmpty());
    }

    @Test
    void total_closedAccount_isLeftOut() throws Exception {
        long ana = registerCustomer();
        deposit(ana, openAccount(ana, "EUR"), "80.00");
        String closed = openAccount(ana, "EUR");
        mockMvc.perform(delete("/api/accounts/{iban}", closed).with(asCustomer(ana)))
                .andExpect(status().isNoContent());

        total(asCustomer(ana), ana, "EUR")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(80.00))
                .andExpect(jsonPath("$.accounts").value(1));
    }

    @Test
    void total_noAccounts_isZero() throws Exception {
        long ana = registerCustomer();

        total(asCustomer(ana), ana, "GBP")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("GBP"))
                .andExpect(jsonPath("$.total").value(0.00))
                .andExpect(jsonPath("$.accounts").value(0));
    }

    @Test
    void total_asAdmin_returns200() throws Exception {
        long ana = registerCustomer();
        deposit(ana, openAccount(ana, "EUR"), "10.00");

        total(asAdmin(), ana, "EUR")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(10.00));
    }

    @Test
    void total_anotherCustomer_returns403() throws Exception {
        long ana = registerCustomer();
        deposit(ana, openAccount(ana, "EUR"), "10.00");

        total(asCustomer(registerCustomer()), ana, "EUR")
                .andExpect(status().isForbidden());
    }

    @Test
    void total_unknownOrMissingCurrency_returns400() throws Exception {
        long ana = registerCustomer();

        total(asCustomer(ana), ana, "XYZ")
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/customers/{id}/total-balance", ana).with(asCustomer(ana)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void total_providerDown_returns503WithRetryAfter() throws Exception {
        when(provider.fetchRates(any())).thenThrow(new ExchangeProviderException("down"));
        long ana = registerCustomer();
        deposit(ana, openAccount(ana, "USD"), "10.00");

        total(asCustomer(ana), ana, "EUR")
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().exists("Retry-After"));
    }

    // Version 1.0 is the default: the answer of before, deprecated
    @Test
    void total_withoutVersion_isVersion1WithTheDeprecationHeader() throws Exception {
        long ana = registerCustomer();
        deposit(ana, openAccount(ana, "EUR"), "100.25");

        total(asCustomer(ana), ana, "EUR")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(100.25))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(header().exists("Deprecation"));
    }

    @Test
    void total_version1_returnsTheSameBodyAndHeaders() throws Exception {
        long ana = registerCustomer();
        deposit(ana, openAccount(ana, "EUR"), "100.25");

        totalInVersion("1.0", asCustomer(ana), ana, "EUR")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(100.25))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(header().exists("Deprecation"))
                .andExpect(header().exists("Sunset"));
    }

    // The same figure as 1.0, but the total travels with its currency
    @Test
    void total_version2_returnsTheTotalAsMoneyWithoutDeprecation() throws Exception {
        when(provider.fetchRates(AccountCurrency.USD))
                .thenReturn(Map.of(AccountCurrency.EUR, new BigDecimal("0.9249"),
                        AccountCurrency.GBP, new BigDecimal("0.7890")));
        long ana = registerCustomer();
        deposit(ana, openAccount(ana, "EUR"), "100.00");
        deposit(ana, openAccount(ana, "USD"), "50.00");

        totalInVersion("2.0", asCustomer(ana), ana, "EUR")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total.amount").value(146.24))
                .andExpect(jsonPath("$.total.currency").value("EUR"))
                .andExpect(jsonPath("$.accounts").value(2))
                .andExpect(jsonPath("$.fetchedAt").isNotEmpty())
                .andExpect(jsonPath("$.currency").doesNotExist())
                .andExpect(header().doesNotExist("Deprecation"));
    }

    @Test
    void total_version2_nothingConverted_hasNoFetchedAt() throws Exception {
        long ana = registerCustomer();
        deposit(ana, openAccount(ana, "USD"), "10.00");

        totalInVersion("2.0", asCustomer(ana), ana, "USD")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total.amount").value(10.00))
                .andExpect(jsonPath("$.fetchedAt").value(nullValue()));
    }

    // The same service call, so the same rules
    @Test
    void total_version2_anotherCustomerOrMissingCurrency_returns403Or400() throws Exception {
        long ana = registerCustomer();
        deposit(ana, openAccount(ana, "EUR"), "10.00");

        totalInVersion("2.0", asCustomer(registerCustomer()), ana, "EUR")
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/customers/{id}/total-balance", ana)
                        .header("API-Version", "2.0")
                        .with(asCustomer(ana)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void total_version3_returns400() throws Exception {
        long ana = registerCustomer();

        totalInVersion("3.0", asCustomer(ana), ana, "EUR")
                .andExpect(status().isBadRequest());
    }

    private ResultActions totalInVersion(String version, RequestPostProcessor caller, long customerId,
                                         String currency) throws Exception {
        return mockMvc.perform(get("/api/customers/{id}/total-balance", customerId)
                .param("currency", currency)
                .header("API-Version", version)
                .with(caller));
    }

    private ResultActions total(RequestPostProcessor caller, long customerId, String currency) throws Exception {
        return mockMvc.perform(get("/api/customers/{id}/total-balance", customerId)
                .param("currency", currency)
                .with(caller));
    }

    private void deposit(long customerId, String iban, String amount) throws Exception {
        mockMvc.perform(post("/api/accounts/{iban}/deposits", iban)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": %s}".formatted(amount)))
                .andExpect(status().isCreated());
    }

    private String openAccount(long customerId, String currency) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/customers/{id}/accounts", customerId)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"CHECKING\", \"currency\": \"%s\"}".formatted(currency)))
                .andExpect(status().isCreated())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.iban");
    }

    private long registerCustomer() throws Exception {
        String unique = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
        String body = """
                {
                  "documentType": "PASSPORT",
                  "documentCountry": "PT",
                  "documentNumber": "%s",
                  "password": "CorrectHorse42!",
                  "confirmPassword": "CorrectHorse42!",
                  "firstName": "Ana",
                  "firstSurname": "Silva",
                  "email": "%s@example.com",
                  "phone": "+351 910 000 000",
                  "address": "Rua Augusta 10, Lisboa",
                  "birthDate": "1990-05-17"
                }
                """.formatted(unique, unique.toLowerCase(Locale.ROOT));
        MvcResult result = mockMvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }
}
