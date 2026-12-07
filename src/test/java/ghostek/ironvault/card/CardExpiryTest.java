package ghostek.ironvault.card;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The nightly job that cancels the cards past their expiry date (#234). The dates are moved with JdbcTemplate
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class CardExpiryTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CardService cardService;

    @Autowired
    private CardExpiryJob cardExpiryJob;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private AccountRepository accountRepository;

    private LocalDate today;
    private long ana;
    private String iban;

    // The job looks at every card, so each test starts without any
    @BeforeEach
    void openAccount() throws Exception {
        cardRepository.deleteAll();
        today = LocalDate.now(ZoneOffset.UTC);
        ana = registerCustomer();
        MvcResult result = mockMvc.perform(post("/api/customers/{id}/accounts", ana)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"CHECKING\", \"currency\": \"EUR\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        iban = JsonPath.read(result.getResponse().getContentAsString(), "$.iban");
    }

    // Cards point to accounts, so they go first
    @AfterEach
    void deleteAll() {
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void cancelExpiredCards_expiredYesterday_isCancelled() throws Exception {
        long card = issueCardExpiringOn(today.minusDays(1));

        cardService.cancelExpiredCards();

        statusOf(card, "CANCELLED");
    }

    @Test
    void cancelExpiredCards_blockedAndExpired_isCancelledToo() throws Exception {
        long card = issueCardExpiringOn(today.minusDays(1));
        setStatus(card, "BLOCKED");

        cardService.cancelExpiredCards();

        statusOf(card, "CANCELLED");
    }

    // The expiry date is the last valid day: a card that expires today still works today
    @Test
    void cancelExpiredCards_expiresTodayOrJustIssued_staysActive() throws Exception {
        long expiresToday = issueCardExpiringOn(today);
        long justIssued = issueCard();

        cardService.cancelExpiredCards();

        statusOf(expiresToday, "ACTIVE");
        statusOf(justIssued, "ACTIVE");
    }

    @Test
    void cancelExpiredCards_countsTheCardsItCancelledOnce() throws Exception {
        issueCardExpiringOn(today.minusDays(1));
        setStatus(issueCardExpiringOn(today.minusDays(1)), "BLOCKED");
        issueCardExpiringOn(today);
        issueCard();

        assertThat(cardService.cancelExpiredCards()).isEqualTo(2);
        assertThat(cardService.cancelExpiredCards()).isZero();
    }

    @Test
    void cancelExpiredCards_alreadyCancelled_isNotCounted() throws Exception {
        long card = issueCardExpiringOn(today.minusDays(1));
        setStatus(card, "CANCELLED");

        assertThat(cardService.cancelExpiredCards()).isZero();
    }

    // The job has no logged-in user: it runs without throwing and says how many it cancelled
    @Test
    void job_withoutAUser_cancelsAndLogsHowMany(CapturedOutput output) throws Exception {
        long card = issueCardExpiringOn(today.minusDays(1));

        cardExpiryJob.cancelExpiredCards();

        statusOf(card, "CANCELLED");
        assertThat(output).contains("Card expiry: 1 expired card(s) cancelled");
    }

    private long issueCardExpiringOn(LocalDate expiryDate) throws Exception {
        long card = issueCard();
        jdbcTemplate.update("update cards set expiry_date = ? where id = ?", expiryDate, card);
        return card;
    }

    private long issueCard() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/accounts/{iban}/cards", iban).with(asCustomer(ana)))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private void setStatus(long card, String newStatus) throws Exception {
        mockMvc.perform(put("/api/cards/{id}/status", card)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"%s\"}".formatted(newStatus)))
                .andExpect(status().isOk());
    }

    private void statusOf(long card, String expected) throws Exception {
        mockMvc.perform(get("/api/cards/{id}", card).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(expected));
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
