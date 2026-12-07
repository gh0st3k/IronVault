package ghostek.ironvault.statement;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.transaction.TransactionRepository;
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

import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// A statement whose job never ran ends FAILED (#171). The tests call failPendingCreatedBefore with the moment they
// need instead of waiting for the schedule, and the statements are saved directly, so no job builds them
@SpringBootTest(properties = "app.statements.delay=0s")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StatementCleanupTest {

    private static final YearMonth THIS_MONTH = YearMonth.now(ZoneOffset.UTC);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StatementCalculator statementCalculator;

    @Autowired
    private StatementRepository statementRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private AccountRepository accountRepository;

    private long ana;
    private String iban;

    // The method counts every PENDING statement in the table, so each test starts from an empty one
    @BeforeEach
    void openAccount() throws Exception {
        deleteAll();
        ana = registerCustomer();
        iban = openAccount(ana);
    }

    // Statements and movements point to accounts, so they go first
    @AfterEach
    void deleteAll() {
        statementRepository.deleteAll();
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void failPendingCreatedBefore_aLaterMoment_failsItAndANewRequestBuildsAnother() throws Exception {
        Statement pending = save(StatementStatus.PENDING);

        int failed = statementCalculator.failPendingCreatedBefore(pending.getCreatedAt().plusSeconds(1));

        assertThat(failed).isEqualTo(1);
        mockMvc.perform(get("/api/statements/{id}", pending.getId()).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"));
        MvcResult result = mockMvc.perform(post("/api/accounts/{iban}/statements", iban)
                        .param("month", THIS_MONTH.toString())
                        .with(asCustomer(ana)))
                .andExpect(status().isAccepted())
                .andReturn();
        long newId = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
        assertThat(newId).isNotEqualTo(pending.getId());
        waitUntilDone(newId);
    }

    @Test
    void failPendingCreatedBefore_anEarlierMoment_leavesItPending() {
        Statement pending = save(StatementStatus.PENDING);

        int failed = statementCalculator.failPendingCreatedBefore(pending.getCreatedAt().minusSeconds(1));

        assertThat(failed).isZero();
        assertThat(statusOf(pending.getId())).isEqualTo(StatementStatus.PENDING);
    }

    @Test
    void failPendingCreatedBefore_aReadyStatement_isNotTouched() {
        Statement ready = save(StatementStatus.READY);

        int failed = statementCalculator.failPendingCreatedBefore(OffsetDateTime.now(ZoneOffset.UTC).plusDays(1));

        assertThat(failed).isZero();
        assertThat(statusOf(ready.getId())).isEqualTo(StatementStatus.READY);
    }

    private StatementStatus statusOf(Long id) {
        return statementRepository.findById(id).orElseThrow().getStatus();
    }

    private Statement save(StatementStatus status) {
        Statement statement = new Statement();
        statement.setAccount(accountRepository.findByIban(iban).orElseThrow());
        statement.setMonth(THIS_MONTH.atDay(1));
        statement.setStatus(status);
        return statementRepository.save(statement);
    }

    // The new request starts a job on another thread; the test waits for it so deleteAll never races it
    private void waitUntilDone(long id) throws InterruptedException {
        for (int attempt = 0; attempt < 50; attempt++) {
            if (statusOf(id) != StatementStatus.PENDING) {
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Statement " + id + " stayed PENDING");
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
