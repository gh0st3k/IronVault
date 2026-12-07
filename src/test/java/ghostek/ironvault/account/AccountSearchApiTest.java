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
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// GET /api/accounts: the administrator searches every account of the bank with optional filters (#232)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountSearchApiTest {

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

    private long bob;
    private String checkingEur;
    private String savingsEur;
    private String checkingUsd;

    // The search covers the whole table, so each test starts from an empty one: a checking account in EUR, a
    // savings account in EUR that an administrator freezes, and a checking account in USD of another customer
    @BeforeEach
    void openAccounts() throws Exception {
        deleteAll();
        long ana = registerCustomer();
        bob = registerCustomer();
        checkingEur = openAccount(ana, "CHECKING", "EUR");
        savingsEur = openAccount(ana, "SAVINGS", "EUR");
        checkingUsd = openAccount(bob, "CHECKING", "USD");
        mockMvc.perform(put("/api/accounts/{iban}/status", savingsEur)
                        .with(asAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"FROZEN\"}"))
                .andExpect(status().isOk());
    }

    // Everything that points to an account goes first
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
    void search_noFilter_returnsEveryAccountInIdOrder() throws Exception {
        mockMvc.perform(get("/api/accounts").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].iban").value(contains(checkingEur, savingsEur, checkingUsd)))
                .andExpect(jsonPath("$.page.totalElements").value(3));
    }

    @Test
    void search_byStatusTypeAndCurrency_combinesTheFilters() throws Exception {
        mockMvc.perform(get("/api/accounts").param("status", "FROZEN").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].iban").value(contains(savingsEur)));
        mockMvc.perform(get("/api/accounts").param("type", "CHECKING").param("currency", "EUR").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].iban").value(contains(checkingEur)));
    }

    // Closed accounts are in the bank too: no filter leaves them out
    @Test
    void search_closed_isEmptyUntilTheOwnerClosesOne() throws Exception {
        mockMvc.perform(get("/api/accounts").param("status", "CLOSED").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());

        mockMvc.perform(delete("/api/accounts/{iban}", checkingUsd).with(asCustomer(bob)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/accounts").param("status", "CLOSED").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].iban").value(contains(checkingUsd)));
    }

    @Test
    void search_pages_splitTheAccounts() throws Exception {
        mockMvc.perform(get("/api/accounts").param("size", "2").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].iban").value(contains(checkingEur, savingsEur)))
                .andExpect(jsonPath("$.page.totalPages").value(2));
        mockMvc.perform(get("/api/accounts").param("size", "2").param("page", "1").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].iban").value(contains(checkingUsd)));
    }

    // The order is the bank's, by id, whatever the client asks for
    @Test
    void search_withASort_keepsTheIdOrder() throws Exception {
        mockMvc.perform(get("/api/accounts").param("sort", "balance,desc").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].iban").value(contains(checkingEur, savingsEur, checkingUsd)));
    }

    // No view is active, so each account has its seven fields
    @Test
    void search_showsEveryFieldOfTheAccount() throws Exception {
        mockMvc.perform(get("/api/accounts").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].customerId").value(everyItem(notNullValue())))
                .andExpect(jsonPath("$.content[*].createdAt").value(everyItem(notNullValue())))
                .andExpect(jsonPath("$.content.length()").value(3));
    }

    // It has no version of its own: 2.0 answers the same
    @Test
    void search_version2_returnsTheSameAnswer() throws Exception {
        mockMvc.perform(get("/api/accounts").header("API-Version", "2.0").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].iban").value(contains(checkingEur, savingsEur, checkingUsd)))
                .andExpect(jsonPath("$.content[0].balance").isNumber())
                .andExpect(jsonPath("$.content[0].currency").value("EUR"));
    }

    @Test
    void search_asCustomer_returns403() throws Exception {
        mockMvc.perform(get("/api/accounts").with(asCustomer(bob)))
                .andExpect(status().isForbidden());
    }

    @Test
    void search_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/accounts"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void search_unknownStatus_returns400() throws Exception {
        mockMvc.perform(get("/api/accounts").param("status", "OPEN").with(asAdmin()))
                .andExpect(status().isBadRequest());
    }

    private String openAccount(long customerId, String type, String currency) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/customers/{id}/accounts", customerId)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"%s\", \"currency\": \"%s\"}".formatted(type, currency)))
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
