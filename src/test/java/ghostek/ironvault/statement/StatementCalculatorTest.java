package ghostek.ironvault.statement;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.account.AccountService;
import ghostek.ironvault.transaction.TransactionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The figures of a statement against a real ledger. Movements are made through the API; one is then moved
// back to last month with SQL, since createdAt is always set to now when a movement is saved
// Same properties as StatementApiTest, so both share one Spring context
@SpringBootTest(properties = "app.statements.delay=0s")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StatementCalculatorTest {

    private static final YearMonth THIS_MONTH = YearMonth.now(ZoneOffset.UTC);
    private static final YearMonth LAST_MONTH = THIS_MONTH.minusMonths(1);
    // The SQL updates touch only the movements of the test's own account
    private static final String OF_ACCOUNT = "account_id = (SELECT id FROM accounts WHERE iban = ?)";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StatementCalculator calculator;

    @Autowired
    private StatementRepository statementRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private AccountService accountService;

    @Autowired
    private JdbcTemplate jdbc;

    // Statements and movements point to accounts, so they go first
    @AfterEach
    void deleteAll() {
        statementRepository.deleteAll();
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void fill_movementsThisMonthAndBefore_computesTheFiguresOfThisMonth() {
        String iban = accountWithMovements();

        Statement statement = calculate(iban, THIS_MONTH);

        assertThat(statement.getStatus()).isEqualTo(StatementStatus.READY);
        assertThat(statement.getOpeningBalance()).isEqualByComparingTo("100.00");
        assertThat(statement.getTotalIn()).isEqualByComparingTo("50.00");
        assertThat(statement.getTotalOut()).isEqualByComparingTo("20.00");
        assertThat(statement.getClosingBalance()).isEqualByComparingTo("130.00");
        assertThat(statement.getMovementCount()).isEqualTo(2);
        assertThat(statement.getReadyAt()).isNotNull();
    }

    @Test
    void fill_lastMonth_countsOnlyTheMovementOfLastMonth() {
        String iban = accountWithMovements();

        Statement statement = calculate(iban, LAST_MONTH);

        assertThat(statement.getOpeningBalance()).isEqualByComparingTo("0");
        assertThat(statement.getTotalIn()).isEqualByComparingTo("100.00");
        assertThat(statement.getTotalOut()).isEqualByComparingTo("0");
        assertThat(statement.getClosingBalance()).isEqualByComparingTo("100.00");
        assertThat(statement.getMovementCount()).isEqualTo(1);
    }

    // A month without movements keeps the balance it started with
    @Test
    void fill_monthWithoutMovements_closesWithTheOpeningBalance() {
        String iban = accountWithMovements();
        // Move this month's movements away too, so only the old deposit is left before this month
        jdbc.update("UPDATE transactions SET created_at = ? WHERE created_at >= ? AND " + OF_ACCOUNT,
                LAST_MONTH.atDay(20).atStartOfDay().atOffset(ZoneOffset.UTC),
                THIS_MONTH.atDay(1).atStartOfDay().atOffset(ZoneOffset.UTC), iban);

        Statement statement = calculate(iban, THIS_MONTH);

        assertThat(statement.getOpeningBalance()).isEqualByComparingTo("130.00");
        assertThat(statement.getClosingBalance()).isEqualByComparingTo("130.00");
        assertThat(statement.getTotalIn()).isEqualByComparingTo("0");
        assertThat(statement.getTotalOut()).isEqualByComparingTo("0");
        assertThat(statement.getMovementCount()).isZero();
    }

    @Test
    void markFailed_pendingStatement_becomesFailedWithoutFigures() {
        String iban = accountWithMovements();
        Long id = pendingStatement(iban, THIS_MONTH);

        calculator.markFailed(id);

        Statement statement = statementRepository.findById(id).orElseThrow();
        assertThat(statement.getStatus()).isEqualTo(StatementStatus.FAILED);
        assertThat(statement.getTotalIn()).isNull();
        assertThat(statement.getReadyAt()).isNull();
    }

    // Deposit 100 last month; this month deposit 50 and withdraw 20
    private String accountWithMovements() {
        try {
            long customerId = registerCustomer();
            String iban = openAccount(customerId);
            move(customerId, iban, "deposits", "100.00");
            jdbc.update("UPDATE transactions SET created_at = ? WHERE " + OF_ACCOUNT,
                    LAST_MONTH.atDay(15).atStartOfDay().atOffset(ZoneOffset.UTC), iban);
            move(customerId, iban, "deposits", "50.00");
            move(customerId, iban, "withdrawals", "20.00");
            return iban;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Statement calculate(String iban, YearMonth month) {
        Long id = pendingStatement(iban, month);
        calculator.fill(id);
        return statementRepository.findById(id).orElseThrow();
    }

    private Long pendingStatement(String iban, YearMonth month) {
        Statement statement = new Statement();
        statement.setAccount(accountService.getEntityByIban(iban));
        statement.setMonth(month.atDay(1));
        statement.setStatus(StatementStatus.PENDING);
        return statementRepository.save(statement).getId();
    }

    private void move(long customerId, String iban, String kind, String amount) throws Exception {
        mockMvc.perform(post("/api/accounts/{iban}/" + kind, iban)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": %s}".formatted(amount)))
                .andExpect(status().isCreated());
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
