package ghostek.ironvault.statement;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The nightly purge of failed statements (#279). The cron is off in the test properties, so the job only runs
// when a test calls it. The statements are saved directly and their created_at moved back with SQL: the column is
// written by @CreationTimestamp and never updated through the entity. The cleanup of stuck statements runs every
// minute; with stuck-after set far away it never turns the old PENDING one FAILED in the middle of a test
@SpringBootTest(properties = "app.statements.stuck-after=36500d")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StatementPurgeJobTest {

    private static final YearMonth THIS_MONTH = YearMonth.now(ZoneOffset.UTC);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StatementPurgeJob statementPurgeJob;

    @Autowired
    private StatementService statementService;

    @Autowired
    private StatementRepository statementRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String iban;

    // The purge looks at the whole table, so each test starts from an empty one
    @BeforeEach
    void openAccount() throws Exception {
        deleteAll();
        long ana = registerCustomer();
        iban = openAccount(ana);
    }

    // Statements point to accounts, so they go first
    @AfterEach
    void deleteAll() {
        statementRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void purgeFailed_aFailedStatementOfEightDays_isGone_oneOfSixStays() {
        long old = saveDaysAgo(StatementStatus.FAILED, 8);
        long recent = saveDaysAgo(StatementStatus.FAILED, 6);

        statementPurgeJob.purgeFailed();

        assertThat(statementRepository.existsById(old)).isFalse();
        assertThat(statementRepository.existsById(recent)).isTrue();
    }

    // Only FAILED ones go: a READY statement holds figures, and a PENDING one is the cleanup's business
    @Test
    void purgeFailed_readyAndPendingStatementsOfThirtyDays_stay() {
        long ready = saveDaysAgo(StatementStatus.READY, 30);
        long pending = saveDaysAgo(StatementStatus.PENDING, 30);

        statementPurgeJob.purgeFailed();

        assertThat(statementRepository.existsById(ready)).isTrue();
        assertThat(statementRepository.existsById(pending)).isTrue();
    }

    @Test
    void purgeFailed_returnsHowManyItDeleted() {
        saveDaysAgo(StatementStatus.FAILED, 8);
        saveDaysAgo(StatementStatus.FAILED, 20);
        saveDaysAgo(StatementStatus.FAILED, 1);

        assertThat(statementService.purgeFailed()).isEqualTo(2);
        assertThat(statementService.purgeFailed()).isZero();
    }

    private long saveDaysAgo(StatementStatus status, int days) {
        Statement statement = new Statement();
        statement.setAccount(accountRepository.findByIban(iban).orElseThrow());
        statement.setMonth(THIS_MONTH.atDay(1));
        statement.setStatus(status);
        long id = statementRepository.save(statement).getId();
        jdbcTemplate.update("update statements set created_at = ? where id = ?",
                OffsetDateTime.now(ZoneOffset.UTC).minusDays(days), id);
        return id;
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
