package ghostek.ironvault.card;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.account.Iban;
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
import org.springframework.test.web.servlet.ResultActions;

import java.time.ZoneOffset;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Whole flow against a real PostgreSQL in Docker: the customer and the account are created through the API.
// Every request carries the token of the customer who owns the account
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CardApiTest {

    // Valid IBAN with our bank code, but the sequence is far from reaching this account number
    private static final String UNKNOWN_IBAN = Iban.generate(9_999_999_999L);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private AccountRepository accountRepository;

    private long customerId;
    private String iban;

    @BeforeEach
    void openAccount() throws Exception {
        customerId = registerCustomer();
        MvcResult result = mockMvc.perform(post("/api/customers/{customerId}/accounts", customerId)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type": "CHECKING", "currency": "EUR"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        iban = JsonPath.read(result.getResponse().getContentAsString(), "$.iban");
    }

    // Cards point to accounts, and the other tests delete accounts and customers: the cards go first
    @AfterEach
    void deleteCardsAndAccounts() {
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void issue_activeAccount_returns201WithMaskedNumberAndNoFullNumber() throws Exception {
        String expiry = YearMonth.now(ZoneOffset.UTC).plusYears(4).format(DateTimeFormatter.ofPattern("MM/yy"));

        MvcResult result = issue(iban)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.maskedNumber").value(matchesPattern(
                        "\\*\\*\\*\\* \\*\\*\\*\\* \\*\\*\\*\\* \\d{4}")))
                .andExpect(jsonPath("$.expiry").value(expiry))
                .andExpect(jsonPath("$.type").value("DEBIT"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.dailyLimit").value(1000.00))
                .andExpect(jsonPath("$.accountIban").value(iban))
                .andExpect(jsonPath("$.number").doesNotExist())
                .andExpect(jsonPath("$.cvv").doesNotExist())
                .andReturn();

        long id = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
        Card stored = cardRepository.findById(id).orElseThrow();
        assertThat(CardNumbers.isValid(stored.getNumber())).isTrue();
        assertThat(result.getResponse().getContentAsString()).doesNotContain(stored.getNumber());
        assertThat(result.getResponse().getHeader("Location")).endsWith("/api/cards/" + id);
    }

    @Test
    void issue_frozenAccount_returns409AndSavesNothing() throws Exception {
        // Freezing arrives with a later task, so the test changes the account directly
        Account account = accountRepository.findByIban(iban).orElseThrow();
        account.setStatus(AccountStatus.FROZEN);
        accountRepository.save(account);

        issue(iban)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        assertThat(cardRepository.count()).isZero();
    }

    @Test
    void issue_unknownAccount_returns404() throws Exception {
        mockMvc.perform(post("/api/accounts/{iban}/cards", UNKNOWN_IBAN).with(asAdmin()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void get_existingCard_returns200WithMaskedNumber() throws Exception {
        long id = issueCard();

        mockMvc.perform(get("/api/cards/{id}", id).with(asCustomer(customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.accountIban").value(iban))
                .andExpect(jsonPath("$.number").doesNotExist());
    }

    @Test
    void get_unknownCard_returns404() throws Exception {
        mockMvc.perform(get("/api/cards/{id}", Long.MAX_VALUE).with(asAdmin()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void list_accountWithTwoCards_returnsBothInIssueOrder() throws Exception {
        long first = issueCard();
        long second = issueCard();

        mockMvc.perform(get("/api/accounts/{iban}/cards", iban).with(asCustomer(customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(first))
                .andExpect(jsonPath("$[1].id").value(second));
    }

    @Test
    void list_accountWithoutCards_returnsEmptyList() throws Exception {
        mockMvc.perform(get("/api/accounts/{iban}/cards", iban).with(asCustomer(customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void list_unknownAccount_returns404() throws Exception {
        mockMvc.perform(get("/api/accounts/{iban}/cards", UNKNOWN_IBAN).with(asAdmin()))
                .andExpect(status().isNotFound());
    }

    @Test
    void changeStatus_activeToBlocked_returns200() throws Exception {
        long id = issueCard();

        changeStatus(id, "BLOCKED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));
        assertThat(cardRepository.findById(id).orElseThrow().getStatus()).isEqualTo(CardStatus.BLOCKED);
    }

    @Test
    void changeStatus_blockedToActive_returns200() throws Exception {
        long id = issueCard();
        changeStatus(id, "BLOCKED").andExpect(status().isOk());

        changeStatus(id, "ACTIVE")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void changeStatus_activeToCancelled_returns200() throws Exception {
        long id = issueCard();

        changeStatus(id, "CANCELLED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void changeStatus_blockedToCancelled_returns200() throws Exception {
        long id = issueCard();
        changeStatus(id, "BLOCKED").andExpect(status().isOk());

        changeStatus(id, "CANCELLED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void changeStatus_sameStatus_returns200WithoutChange() throws Exception {
        long id = issueCard();

        changeStatus(id, "ACTIVE")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void changeStatus_cancelledToActive_returns409AndStaysCancelled() throws Exception {
        long id = issueCard();
        changeStatus(id, "CANCELLED").andExpect(status().isOk());

        changeStatus(id, "ACTIVE")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
        assertThat(cardRepository.findById(id).orElseThrow().getStatus()).isEqualTo(CardStatus.CANCELLED);
    }

    @Test
    void changeStatus_cancelledToBlocked_returns409() throws Exception {
        long id = issueCard();
        changeStatus(id, "CANCELLED").andExpect(status().isOk());

        changeStatus(id, "BLOCKED")
                .andExpect(status().isConflict());
    }

    // The same status again is no change, even for a cancelled card: repeating a PUT is safe
    @Test
    void changeStatus_cancelledToCancelled_returns200() throws Exception {
        long id = issueCard();
        changeStatus(id, "CANCELLED").andExpect(status().isOk());

        changeStatus(id, "CANCELLED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void changeStatus_unknownValue_returns400() throws Exception {
        long id = issueCard();

        changeStatus(id, "STOLEN")
                .andExpect(status().isBadRequest());
        assertThat(cardRepository.findById(id).orElseThrow().getStatus()).isEqualTo(CardStatus.ACTIVE);
    }

    @Test
    void changeStatus_missingStatus_returns400WithFieldError() throws Exception {
        long id = issueCard();

        mockMvc.perform(put("/api/cards/{id}/status", id)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.status").exists());
    }

    @Test
    void changeStatus_unknownCard_returns404() throws Exception {
        mockMvc.perform(put("/api/cards/{id}/status", Long.MAX_VALUE)
                        .with(asAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status": "BLOCKED"}
                                """))
                .andExpect(status().isNotFound());
    }

    private ResultActions changeStatus(long id, String newStatus) throws Exception {
        return mockMvc.perform(put("/api/cards/{id}/status", id)
                .with(asCustomer(customerId))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"status": "%s"}
                        """.formatted(newStatus)));
    }

    private long issueCard() throws Exception {
        MvcResult result = issue(iban).andExpect(status().isCreated()).andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private ResultActions issue(String accountIban) throws Exception {
        return mockMvc.perform(post("/api/accounts/{iban}/cards", accountIban).with(asCustomer(customerId)));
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
