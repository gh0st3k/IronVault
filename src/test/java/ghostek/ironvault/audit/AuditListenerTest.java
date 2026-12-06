package ghostek.ironvault.audit;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.transaction.TransactionRepository;
import ghostek.ironvault.transaction.TransferRepository;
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

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Transfers through the whole application; the audit line is written on another thread after the commit, so
// the tests wait for it a few seconds instead of reading it at once
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuditListenerTest {

    private static final Duration WAIT = Duration.ofSeconds(5);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuditEntryRepository auditEntryRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private AccountRepository accountRepository;

    // Ledger rows point to transfers and accounts, transfers to accounts: delete in that order
    @AfterEach
    void deleteAll() {
        auditEntryRepository.deleteAll();
        transactionRepository.deleteAll();
        transferRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void transfer_completed_recordsExactlyOneAuditLine() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String from = openAccount(ana);
        String to = openAccount(bea);
        deposit(ana, from, "100.00");

        MvcResult result = transfer(ana, from, to, "40.00").andExpect(status().isCreated()).andReturn();
        long transferId = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();

        assertThat(waitForEntries(from, 1)).singleElement().satisfies(entry -> {
            assertThat(entry.getTransferId()).isEqualTo(transferId);
            assertThat(entry.getFromIban()).isEqualTo(from);
            assertThat(entry.getToIban()).isEqualTo(to);
            assertThat(entry.getAmount()).isEqualByComparingTo("40.00");
            assertThat(entry.getCurrency()).isEqualTo(AccountCurrency.EUR);
            assertThat(entry.getCompletedAt()).isNotNull();
            assertThat(entry.getRecordedAt()).isNotNull();
        });
    }

    // The refused transfer rolls back, so its event never reaches the listener. A completed transfer made
    // afterwards shows the listener was running: once its line is there, the refused one would be there too
    @Test
    void transfer_refusedForInsufficientFunds_recordsNothing() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String from = openAccount(ana);
        String to = openAccount(bea);
        deposit(ana, from, "10.00");

        transfer(ana, from, to, "50.00").andExpect(status().isUnprocessableContent());
        transfer(ana, from, to, "5.00").andExpect(status().isCreated());

        assertThat(waitForEntries(from, 1)).singleElement()
                .satisfies(entry -> assertThat(entry.getAmount()).isEqualByComparingTo("5.00"));
    }

    // Polls until the account has at least the expected number of lines, then waits a little more so an
    // extra line would show up too. Only the test's own account counts: lines from other test classes may
    // still be arriving
    private List<AuditEntry> waitForEntries(String fromIban, int expected) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (entriesFrom(fromIban).size() < expected && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        Thread.sleep(200);
        return entriesFrom(fromIban);
    }

    private List<AuditEntry> entriesFrom(String fromIban) {
        return auditEntryRepository.findAll().stream()
                .filter(entry -> entry.getFromIban().equals(fromIban))
                .toList();
    }

    private ResultActions transfer(long customerId, String from, String to, String amount) throws Exception {
        return mockMvc.perform(post("/api/transfers")
                .with(asCustomer(customerId))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fromIban\": \"%s\", \"toIban\": \"%s\", \"amount\": %s}".formatted(from, to, amount)));
    }

    private void deposit(long customerId, String iban, String amount) throws Exception {
        mockMvc.perform(post("/api/accounts/{iban}/deposits", iban)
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
