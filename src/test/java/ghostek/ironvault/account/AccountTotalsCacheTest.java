package ghostek.ironvault.account;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.card.CardRepository;
import ghostek.ironvault.standingorder.StandingOrderRepository;
import ghostek.ironvault.statement.StatementRepository;
import ghostek.ironvault.transaction.TransactionRepository;
import ghostek.ironvault.transaction.TransferRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The totals of the bank come from the "accountTotals" cache. @MockitoSpyBean wraps the real repository, so the
// grouped query still runs against the database and the test can count how many times it ran
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountTotalsCacheTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CacheManager cacheManager;

    @MockitoSpyBean
    private AccountRepository accountRepository;

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private StandingOrderRepository standingOrderRepository;

    @Autowired
    private StatementRepository statementRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TransferRepository transferRepository;

    private long ana;

    // Rows deleted straight in the repository do not empty the cache, so it is emptied by hand, and the calls
    // made while preparing the test are forgotten before it starts
    @BeforeEach
    void emptyBankAndCache() throws Exception {
        deleteAll();
        cacheManager.getCache("accountTotals").clear();
        ana = registerCustomer();
        openAccount(ana);
        clearInvocations(accountRepository);
    }

    @AfterEach
    void deleteAll() {
        cardRepository.deleteAll();
        standingOrderRepository.deleteAll();
        statementRepository.deleteAll();
        transactionRepository.deleteAll();
        transferRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void totals_calledTwice_runsTheQueryOnce() throws Exception {
        String first = totals(asAdmin()).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String second = totals(asAdmin()).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(second).isEqualTo(first);
        verify(accountRepository, times(1)).totalsPerCurrencyExcept(any());
    }

    // A new account changes the count at once: opening it empties the cache
    @Test
    void totals_afterOpeningAnAccount_runsTheQueryAgain() throws Exception {
        totals(asAdmin()).andExpect(jsonPath("$[0].accounts").value(1));

        openAccount(ana);

        totals(asAdmin()).andExpect(jsonPath("$[0].accounts").value(2));
        verify(accountRepository, times(2)).totalsPerCurrencyExcept(any());
    }

    // @PreAuthorize is checked before the cache is looked at, so a customer never gets there
    @Test
    void totals_asCustomer_returns403AndNeverRunsTheQuery() throws Exception {
        totals(asCustomer(ana)).andExpect(status().isForbidden());
        totals(asCustomer(ana)).andExpect(status().isForbidden());

        verify(accountRepository, never()).totalsPerCurrencyExcept(any());
    }

    // Even with the totals already in the cache, a customer is still refused
    @Test
    void totals_asCustomerWithTheCacheFull_stillReturns403() throws Exception {
        totals(asAdmin()).andExpect(status().isOk());

        totals(asCustomer(ana)).andExpect(status().isForbidden());
    }

    private ResultActions totals(RequestPostProcessor caller) throws Exception {
        return mockMvc.perform(get("/api/account-totals").with(caller));
    }

    private String openAccount(long customerId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/customers/{id}/accounts", customerId)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"CHECKING\", \"currency\": \"EUR\"}"))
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
