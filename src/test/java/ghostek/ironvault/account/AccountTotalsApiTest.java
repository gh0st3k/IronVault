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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// GET /api/account-totals: the money the bank holds per currency, added up by the database (#247)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountTotalsApiTest {

    @Autowired
    private MockMvc mockMvc;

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

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private CacheManager cacheManager;

    // The totals cover the whole table, so each test starts from an empty bank. Rows deleted straight in the
    // repositories do not empty the "accountTotals" cache, so it is emptied here too
    @BeforeEach
    @AfterEach
    void deleteAll() {
        cacheManager.getCache("accountTotals").clear();
        cardRepository.deleteAll();
        standingOrderRepository.deleteAll();
        statementRepository.deleteAll();
        transactionRepository.deleteAll();
        transferRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void totals_twoCurrencies_oneElementEachInCodeOrder() throws Exception {
        openTheBank();

        totals(asAdmin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].currency").value("EUR"))
                .andExpect(jsonPath("$[0].accounts").value(2))
                .andExpect(jsonPath("$[0].total").value(150.50))
                .andExpect(jsonPath("$[1].currency").value("USD"))
                .andExpect(jsonPath("$[1].accounts").value(1))
                .andExpect(jsonPath("$[1].total").value(0.00));
    }

    // A frozen account still holds its money, as in a customer's total balance
    @Test
    void totals_aFrozenAccount_stillCounts() throws Exception {
        Bank bank = openTheBank();
        mockMvc.perform(put("/api/accounts/{iban}/status", bank.firstEur())
                        .with(asAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"FROZEN\"}"))
                .andExpect(status().isOk());

        totals(asAdmin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].accounts").value(2))
                .andExpect(jsonPath("$[0].total").value(150.50));
    }

    @Test
    void totals_aClosedAccount_isLeftOut() throws Exception {
        Bank bank = openTheBank();
        mockMvc.perform(delete("/api/accounts/{iban}", bank.usd()).with(asCustomer(bank.bob())))
                .andExpect(status().isNoContent());

        totals(asAdmin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].currency").value("EUR"));
    }

    @Test
    void totals_noAccounts_returnsAnEmptyList() throws Exception {
        totals(asAdmin())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    // Each element already carries its currency next to its number: 2.0 answers the same
    @Test
    void totals_version2_returnsTheSameAnswer() throws Exception {
        openTheBank();

        mockMvc.perform(get("/api/account-totals").header("API-Version", "2.0").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].currency").value("EUR"))
                .andExpect(jsonPath("$[0].total").isNumber())
                .andExpect(jsonPath("$[0].total").value(150.50));
    }

    @Test
    void totals_asCustomerOrWithoutToken_returns403Or401() throws Exception {
        Bank bank = openTheBank();

        totals(asCustomer(bank.bob())).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/account-totals")).andExpect(status().isUnauthorized());
    }

    private record Bank(long bob, String firstEur, String usd) {
    }

    // Ana has two accounts in EUR with 100.00 and 50.50, Bob one in USD without money
    private Bank openTheBank() throws Exception {
        long ana = registerCustomer();
        long bob = registerCustomer();
        String firstEur = openAccount(ana, "EUR");
        String secondEur = openAccount(ana, "EUR");
        String usd = openAccount(bob, "USD");
        deposit(ana, firstEur, "100.00");
        deposit(ana, secondEur, "50.50");
        return new Bank(bob, firstEur, usd);
    }

    private ResultActions totals(RequestPostProcessor caller) throws Exception {
        return mockMvc.perform(get("/api/account-totals").with(caller));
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
