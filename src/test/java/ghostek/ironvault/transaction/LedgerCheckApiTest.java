package ghostek.ironvault.transaction;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import org.junit.jupiter.api.AfterEach;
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

import java.math.BigDecimal;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The nightly check that every balance equals the balanceAfter of its account's newest movement (#212)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class LedgerCheckApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LedgerCheckJob ledgerCheckJob;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private AccountRepository accountRepository;

    // Movements point to accounts and transfers: they go first
    @AfterEach
    void deleteAll() {
        transactionRepository.deleteAll();
        transferRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void check_afterNormalMovements_isConsistent() throws Exception {
        moveMoney();

        mockMvc.perform(get("/api/ledger-check").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consistent").value(true))
                .andExpect(jsonPath("$.mismatches").isEmpty())
                .andExpect(jsonPath("$.checkedAt").isNotEmpty());
    }

    // A balance changed behind the ledger's back, as a bug or a hand-made UPDATE would
    @Test
    void check_aBalanceChangedWithoutAMovement_reportsThatAccountAlone() throws Exception {
        String[] ibans = moveMoney();
        jdbcTemplate.update("update accounts set balance = balance + 1 where iban = ?", ibans[0]);
        long lastId = jdbcTemplate.queryForObject("select max(t.id) from transactions t join accounts a "
                + "on a.id = t.account_id where a.iban = ?", Long.class, ibans[0]);
        String ledgerBalance = jdbcTemplate.queryForObject("select balance_after from transactions where id = ?",
                BigDecimal.class, lastId).toPlainString();

        mockMvc.perform(get("/api/ledger-check").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consistent").value(false))
                .andExpect(jsonPath("$.mismatches.length()").value(1))
                .andExpect(jsonPath("$.mismatches[0].iban").value(ibans[0]))
                .andExpect(jsonPath("$.mismatches[0].balance").value(Double.parseDouble(ledgerBalance) + 1))
                .andExpect(jsonPath("$.mismatches[0].ledgerBalance").value(Double.parseDouble(ledgerBalance)))
                .andExpect(jsonPath("$.mismatches[0].lastTransactionId").value(lastId));
    }

    // It starts at zero and nothing changes a balance without a movement, so it is not looked at
    @Test
    void check_anAccountWithoutMovements_isNeverReported() throws Exception {
        String idle = openAccount(registerCustomer());
        jdbcTemplate.update("update accounts set balance = 5 where iban = ?", idle);

        mockMvc.perform(get("/api/ledger-check").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mismatches[*].iban").value(not(hasItem(idle))));
    }

    @Test
    void check_asCustomer_returns403() throws Exception {
        mockMvc.perform(get("/api/ledger-check").with(asCustomer(registerCustomer())))
                .andExpect(status().isForbidden());
    }

    @Test
    void check_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/ledger-check"))
                .andExpect(status().isUnauthorized());
    }

    // The job has no logged-in user: it runs on both states without throwing, and says what it found in the log
    @Test
    void job_onBothStates_logsWithoutThrowing(CapturedOutput output) throws Exception {
        String[] ibans = moveMoney();
        ledgerCheckJob.checkLedger();
        assertThat(output).contains("Ledger check: every balance matches its ledger");

        jdbcTemplate.update("update accounts set balance = balance + 1 where iban = ?", ibans[0]);
        ledgerCheckJob.checkLedger();
        assertThat(output).contains("Ledger mismatch: account " + ibans[0]);
    }

    // Two customers: deposits, a withdrawal and a transfer between them. Returns their IBANs
    private String[] moveMoney() throws Exception {
        long ana = registerCustomer();
        long bob = registerCustomer();
        String anaIban = openAccount(ana);
        String bobIban = openAccount(bob);
        move(ana, anaIban, "deposits", "100.00");
        move(bob, bobIban, "deposits", "50.00");
        move(ana, anaIban, "withdrawals", "20.00");
        mockMvc.perform(post("/api/transfers")
                        .with(asCustomer(ana))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromIban\": \"%s\", \"toIban\": \"%s\", \"amount\": 30.00}"
                                .formatted(anaIban, bobIban)))
                .andExpect(status().isCreated());
        return new String[]{anaIban, bobIban};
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
