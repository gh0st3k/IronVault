package ghostek.ironvault.account;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.card.Card;
import ghostek.ironvault.card.CardRepository;
import ghostek.ironvault.card.CardStatus;
import ghostek.ironvault.common.exception.ResourceNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Whole flow against a real PostgreSQL in Docker: customers are registered through the API,
// so the accounts table, its foreign key and its sequence are tested too.
// Every endpoint needs a token: requests go as the customer who owns the data, or as an admin when there is none
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountApiTest {

    private static final long UNKNOWN_CUSTOMER = Long.MAX_VALUE;
    // Valid IBAN with our bank code, but the sequence is far from reaching this account number
    private static final String UNKNOWN_IBAN = Iban.generate(9_999_999_999L);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private AccountService accountService;

    @Autowired
    private CardRepository cardRepository;

    // The customer tests delete every customer before each test; an account left here would block
    // that delete through the foreign key. Cards point to accounts, so they go first
    @AfterEach
    void deleteAccounts() {
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void open_validRequest_returns201WithLocationAndNewAccount() throws Exception {
        long customerId = registerCustomer();

        MvcResult result = open(customerId, "CHECKING", "EUR")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("CHECKING"))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.balance").value(0))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.id").doesNotExist())
                .andExpect(jsonPath("$.version").doesNotExist())
                .andExpect(jsonPath("$.customer").doesNotExist())
                .andReturn();

        String iban = ibanOf(result);
        assertThat(Iban.isValid(iban)).isTrue();
        assertThat(result.getResponse().getHeader("Location")).endsWith("/api/accounts/" + iban);
    }

    @Test
    void open_twoAccounts_getDifferentIbans() throws Exception {
        long customerId = registerCustomer();

        String first = ibanOf(open(customerId, "CHECKING", "EUR").andExpect(status().isCreated()).andReturn());
        String second = ibanOf(open(customerId, "SAVINGS", "USD").andExpect(status().isCreated()).andReturn());

        assertThat(first).isNotEqualTo(second);
    }

    // Only an admin may open for a customer that is not themselves, so only an admin can see this 404
    @Test
    void open_unknownCustomer_asAdmin_returns404AndSavesNothing() throws Exception {
        open(asAdmin(), UNKNOWN_CUSTOMER, "CHECKING", "EUR")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        assertThat(accountRepository.count()).isZero();
    }

    @Test
    void open_forAnotherCustomer_returns403AndSavesNothing() throws Exception {
        long owner = registerCustomer();
        long other = registerCustomer();

        open(asCustomer(other), owner, "CHECKING", "EUR")
                .andExpect(status().isForbidden())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));

        assertThat(accountRepository.count()).isZero();
    }

    @Test
    void open_forAnyCustomer_asAdmin_returns201() throws Exception {
        long customerId = registerCustomer();

        open(asAdmin(), customerId, "SAVINGS", "EUR")
                .andExpect(status().isCreated());
    }

    @Test
    void open_closedCustomer_returns409AndSavesNothing() throws Exception {
        long customerId = registerCustomer();
        mockMvc.perform(delete("/api/customers/{id}", customerId).with(asCustomer(customerId)))
                .andExpect(status().isNoContent());

        open(customerId, "CHECKING", "EUR")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Business rule violated"));

        assertThat(accountRepository.count()).isZero();
    }

    @Test
    void open_missingType_returns400WithFieldError() throws Exception {
        long customerId = registerCustomer();

        mockMvc.perform(post("/api/customers/{customerId}/accounts", customerId)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currency\": \"EUR\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.type").value("Account type is required"));

        assertThat(accountRepository.count()).isZero();
    }

    @Test
    void open_unknownCurrency_returns400() throws Exception {
        long customerId = registerCustomer();

        open(customerId, "CHECKING", "JPY")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        assertThat(accountRepository.count()).isZero();
    }

    @Test
    void getByIban_existingAccount_returns200() throws Exception {
        long customerId = registerCustomer();
        String iban = openAccount(customerId);

        mockMvc.perform(get("/api/accounts/{iban}", iban).with(asCustomer(customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.iban").value(iban))
                .andExpect(jsonPath("$.type").value("CHECKING"))
                .andExpect(jsonPath("$.balance").value(0))
                .andExpect(jsonPath("$.customer").doesNotExist());
    }

    @Test
    void getByIban_spacesAndLowercase_findsTheSameAccount() throws Exception {
        long customerId = registerCustomer();
        String iban = openAccount(customerId);
        String written = iban.substring(0, 4).toLowerCase(Locale.ROOT) + " " + iban.substring(4, 8) + " "
                + iban.substring(8);

        mockMvc.perform(get("/api/accounts/{iban}", written).with(asCustomer(customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.iban").value(iban));
    }

    @Test
    void getByIban_unknownIban_returns404() throws Exception {
        mockMvc.perform(get("/api/accounts/{iban}", UNKNOWN_IBAN).with(asAdmin()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Resource not found"));
    }

    @Test
    void getEntityByIban_existingAccount_returnsTheEntity() throws Exception {
        String iban = openAccount(registerCustomer());

        assertThat(accountService.getEntityByIban(iban).getIban()).isEqualTo(iban);
    }

    @Test
    void getEntityByIban_unknownIban_throwsNotFound() {
        assertThatThrownBy(() -> accountService.getEntityByIban(UNKNOWN_IBAN))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void list_customerWithTwoAccounts_returnsBothInOpeningOrder() throws Exception {
        long customerId = registerCustomer();
        String first = openAccount(customerId);
        String second = ibanOf(open(customerId, "SAVINGS", "GBP").andExpect(status().isCreated()).andReturn());
        // Another customer's account must not appear in the list
        openAccount(registerCustomer());

        mockMvc.perform(get("/api/customers/{customerId}/accounts", customerId).with(asCustomer(customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].iban").value(first))
                .andExpect(jsonPath("$[1].iban").value(second))
                .andExpect(jsonPath("$[1].type").value("SAVINGS"))
                .andExpect(jsonPath("$[1].currency").value("GBP"));
    }

    // Summary view: the five fields a list needs, without createdAt nor customerId
    @Test
    void list_returnsTheSummaryViewOfEachAccount() throws Exception {
        long customerId = registerCustomer();
        String iban = openAccount(customerId);

        mockMvc.perform(get("/api/customers/{customerId}/accounts", customerId).with(asCustomer(customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].iban").value(iban))
                .andExpect(jsonPath("$[0].type").value("CHECKING"))
                .andExpect(jsonPath("$[0].currency").value("EUR"))
                .andExpect(jsonPath("$[0].balance").value(0))
                .andExpect(jsonPath("$[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$[0].createdAt").doesNotExist())
                .andExpect(jsonPath("$[0].customerId").doesNotExist());
    }

    // Detail view: the summary fields plus createdAt and customerId
    @Test
    void getByIban_returnsTheDetailView() throws Exception {
        long customerId = registerCustomer();
        String iban = openAccount(customerId);

        mockMvc.perform(get("/api/accounts/{iban}", iban).with(asCustomer(customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.iban").value(iban))
                .andExpect(jsonPath("$.type").value("CHECKING"))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.balance").value(0))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.customerId").value(customerId));
    }

    @Test
    void open_returnsTheDetailView() throws Exception {
        long customerId = registerCustomer();

        open(customerId, "SAVINGS", "USD")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.iban").isNotEmpty())
                .andExpect(jsonPath("$.type").value("SAVINGS"))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.balance").value(0))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.customerId").value(customerId));
    }

    @Test
    void list_customerWithoutAccounts_returnsEmptyList() throws Exception {
        long customerId = registerCustomer();

        mockMvc.perform(get("/api/customers/{customerId}/accounts", customerId).with(asCustomer(customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void list_unknownCustomer_returns404() throws Exception {
        mockMvc.perform(get("/api/customers/{customerId}/accounts", UNKNOWN_CUSTOMER).with(asAdmin()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    // Another customer's accounts stay hidden, and so does whether that customer exists at all
    @Test
    void list_anotherCustomer_returns403() throws Exception {
        long owner = registerCustomer();
        openAccount(owner);

        mockMvc.perform(get("/api/customers/{customerId}/accounts", owner).with(asCustomer(registerCustomer())))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void list_anyCustomer_asAdmin_returns200() throws Exception {
        long customerId = registerCustomer();
        openAccount(customerId);

        mockMvc.perform(get("/api/customers/{customerId}/accounts", customerId).with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void close_zeroBalance_returns204AndKeepsTheAccountClosedWithItsCardsCancelled() throws Exception {
        long customerId = registerCustomer();
        String iban = openAccount(customerId);
        long active = issueCard(customerId, iban);
        long blocked = issueCard(customerId, iban);
        Card card = cardRepository.findById(blocked).orElseThrow();
        card.setStatus(CardStatus.BLOCKED);
        cardRepository.save(card);

        mockMvc.perform(delete("/api/accounts/{iban}", iban).with(asCustomer(customerId)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/accounts/{iban}", iban).with(asCustomer(customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
        assertThat(accountRepository.findByIban(iban).orElseThrow().getClosedAt()).isNotNull();
        assertThat(cardRepository.findById(active).orElseThrow().getStatus()).isEqualTo(CardStatus.CANCELLED);
        assertThat(cardRepository.findById(blocked).orElseThrow().getStatus()).isEqualTo(CardStatus.CANCELLED);
    }

    @Test
    void close_nonZeroBalance_returns409AndChangesNothing() throws Exception {
        long customerId = registerCustomer();
        String iban = openAccount(customerId);
        long cardId = issueCard(customerId, iban);
        // Deposits arrive with a later task, so the test sets the balance directly
        Account account = accountRepository.findByIban(iban).orElseThrow();
        account.setBalance(new BigDecimal("10.00"));
        accountRepository.save(account);

        mockMvc.perform(delete("/api/accounts/{iban}", iban).with(asCustomer(customerId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        Account unchanged = accountRepository.findByIban(iban).orElseThrow();
        assertThat(unchanged.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(unchanged.getClosedAt()).isNull();
        assertThat(cardRepository.findById(cardId).orElseThrow().getStatus()).isEqualTo(CardStatus.ACTIVE);
    }

    // DELETE is idempotent: the second one finds the account closed and changes nothing, not even closedAt
    @Test
    void close_twice_returns204BothTimes() throws Exception {
        long customerId = registerCustomer();
        String iban = openAccount(customerId);
        mockMvc.perform(delete("/api/accounts/{iban}", iban).with(asCustomer(customerId)))
                .andExpect(status().isNoContent());
        var closedAt = accountRepository.findByIban(iban).orElseThrow().getClosedAt();

        mockMvc.perform(delete("/api/accounts/{iban}", iban).with(asCustomer(customerId)))
                .andExpect(status().isNoContent());

        assertThat(accountRepository.findByIban(iban).orElseThrow().getClosedAt()).isEqualTo(closedAt);
    }

    @Test
    void close_unknownAccount_returns404() throws Exception {
        mockMvc.perform(delete("/api/accounts/{iban}", UNKNOWN_IBAN).with(asAdmin()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    private long issueCard(long customerId, String iban) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/accounts/{iban}/cards", iban).with(asCustomer(customerId)))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private String openAccount(long customerId) throws Exception {
        return ibanOf(open(customerId, "CHECKING", "EUR").andExpect(status().isCreated()).andReturn());
    }

    // By default the customer opens their own account
    private ResultActions open(long customerId, String type, String currency) throws Exception {
        return open(asCustomer(customerId), customerId, type, currency);
    }

    private ResultActions open(RequestPostProcessor caller, long customerId, String type, String currency)
            throws Exception {
        String body = """
                {"type": "%s", "currency": "%s"}
                """.formatted(type, currency);
        return mockMvc.perform(post("/api/customers/{customerId}/accounts", customerId)
                .with(caller)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private static String ibanOf(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.iban");
    }

    // A passport number and email that no other test uses, so customers never collide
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
