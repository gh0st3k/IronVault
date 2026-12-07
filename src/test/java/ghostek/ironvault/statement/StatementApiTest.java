package ghostek.ironvault.statement;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.transaction.TransactionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The whole flow: ask for a statement, get 202 at once, then poll its Location until the background job is done.
// app.statements.delay=0s keeps the job fast; it still runs on another thread
@SpringBootTest(properties = "app.statements.delay=0s")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StatementApiTest {

    private static final String THIS_MONTH = YearMonth.now(ZoneOffset.UTC).toString();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StatementRepository statementRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private AccountRepository accountRepository;

    // Statements and movements point to accounts, so they go first
    @AfterEach
    void deleteAll() {
        statementRepository.deleteAll();
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void request_validMonth_returns202WithLocationAndPendingStatement() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);

        MvcResult result = mockMvc.perform(post("/api/accounts/{iban}/statements", iban)
                        .param("month", THIS_MONTH)
                        .with(asCustomer(ana)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.iban").value(iban))
                .andExpect(jsonPath("$.month").value(THIS_MONTH))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                // While PENDING the figures have no value yet, so their keys are left out, not sent as null.
                // doesNotExist() also passes for a null value, so the body text is checked for the key itself
                .andExpect(content().string(not(containsString("\"openingBalance\""))))
                .andExpect(content().string(not(containsString("\"closingBalance\""))))
                .andExpect(content().string(not(containsString("\"totalIn\""))))
                .andExpect(content().string(not(containsString("\"totalOut\""))))
                .andExpect(content().string(not(containsString("\"movementCount\""))))
                .andExpect(content().string(not(containsString("\"readyAt\""))))
                .andReturn();

        long id = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
        String location = result.getResponse().getHeader("Location");
        assertThat(location).endsWith("/api/statements/" + id);
        // Wait for the job, so it does not write after the cleanup
        pollUntilDone(ana, location);
    }

    @Test
    void poll_depositsAndWithdrawal_isReadyWithTheRightTotals() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        move(ana, iban, "deposits", "100.00");
        move(ana, iban, "deposits", "50.00");
        move(ana, iban, "withdrawals", "30.00");

        String location = requestStatement(ana, iban);
        String body = pollUntilDone(ana, location);

        assertThat((String) JsonPath.read(body, "$.status")).isEqualTo("READY");
        assertThat(JsonPath.<Number>read(body, "$.openingBalance").doubleValue()).isEqualTo(0.0);
        assertThat(JsonPath.<Number>read(body, "$.totalIn").doubleValue()).isEqualTo(150.0);
        assertThat(JsonPath.<Number>read(body, "$.totalOut").doubleValue()).isEqualTo(30.0);
        assertThat(JsonPath.<Number>read(body, "$.closingBalance").doubleValue()).isEqualTo(120.0);
        assertThat(JsonPath.<Integer>read(body, "$.movementCount")).isEqualTo(3);
        assertThat((String) JsonPath.read(body, "$.readyAt")).isNotEmpty();
    }

    // A month without movements: every figure is there, and 0.00 is a value, not a null to leave out
    @Test
    void poll_noMovements_isReadyWithEveryFigureAtZero() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);

        String location = requestStatement(ana, iban);
        pollUntilDone(ana, location);

        mockMvc.perform(get(location).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.openingBalance").value(0.0))
                .andExpect(jsonPath("$.closingBalance").value(0.0))
                .andExpect(jsonPath("$.totalIn").value(0.0))
                .andExpect(jsonPath("$.totalOut").value(0.0))
                .andExpect(jsonPath("$.movementCount").value(0))
                .andExpect(jsonPath("$.readyAt").isNotEmpty());
    }

    // A repeated request (a double click, a retry) while the statement is being built gets that same statement.
    // The PENDING one is saved here directly, so no job turns it READY during the test
    @Test
    void request_whilePending_returnsTheSameStatementAndSavesNoOther() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        Statement pending = savePending(iban, YearMonth.now(ZoneOffset.UTC));
        String expectedLocation = "/api/statements/" + pending.getId();

        for (int i = 0; i < 2; i++) {
            MvcResult result = mockMvc.perform(post("/api/accounts/{iban}/statements", iban)
                            .param("month", THIS_MONTH)
                            .with(asCustomer(ana)))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.id").value(pending.getId()))
                    .andExpect(jsonPath("$.status").value("PENDING"))
                    .andReturn();
            assertThat(result.getResponse().getHeader("Location")).endsWith(expectedLocation);
        }
        assertThat(statementRepository.count()).isEqualTo(1);
    }

    // A READY statement is not reused: the month so far keeps growing, so asking again builds a new one
    @Test
    void request_afterReady_buildsANewStatement() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        String first = requestStatement(ana, iban);
        pollUntilDone(ana, first);

        String second = requestStatement(ana, iban);
        pollUntilDone(ana, second);

        assertThat(second).isNotEqualTo(first);
        assertThat(statementRepository.count()).isEqualTo(2);
    }

    @Test
    void request_anotherMonthOrAnotherAccount_isNotReused() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        String otherIban = openAccount(ana);
        Statement pending = savePending(iban, YearMonth.now(ZoneOffset.UTC));
        String lastMonth = YearMonth.now(ZoneOffset.UTC).minusMonths(1).toString();

        MvcResult otherMonth = mockMvc.perform(post("/api/accounts/{iban}/statements", iban)
                        .param("month", lastMonth)
                        .with(asCustomer(ana)))
                .andExpect(status().isAccepted())
                .andReturn();
        String otherAccount = requestStatement(ana, otherIban);

        assertThat(otherMonth.getResponse().getHeader("Location")).doesNotEndWith("/" + pending.getId());
        assertThat(otherAccount).doesNotEndWith("/" + pending.getId());
        // Wait for both jobs, so they do not write after the cleanup
        pollUntilDone(ana, otherMonth.getResponse().getHeader("Location"));
        pollUntilDone(ana, otherAccount);
        assertThat(statementRepository.count()).isEqualTo(3);
    }

    @Test
    void request_malformedMonth_returns400() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);

        mockMvc.perform(post("/api/accounts/{iban}/statements", iban).param("month", "2026-13").with(asCustomer(ana)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        assertThat(statementRepository.count()).isZero();
    }

    @Test
    void request_missingMonth_returns400() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);

        mockMvc.perform(post("/api/accounts/{iban}/statements", iban).with(asCustomer(ana)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void request_futureMonth_returns400AndSavesNothing() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        String nextMonth = YearMonth.now(ZoneOffset.UTC).plusMonths(1).toString();

        mockMvc.perform(post("/api/accounts/{iban}/statements", iban).param("month", nextMonth).with(asCustomer(ana)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        assertThat(statementRepository.count()).isZero();
    }

    @Test
    void request_anotherCustomersAccount_returns403AndSavesNothing() throws Exception {
        String anasIban = openAccount(registerCustomer());
        long eva = registerCustomer();

        mockMvc.perform(post("/api/accounts/{iban}/statements", anasIban)
                        .param("month", THIS_MONTH)
                        .with(asCustomer(eva)))
                .andExpect(status().isForbidden());
        assertThat(statementRepository.count()).isZero();
    }

    @Test
    void read_anotherCustomersStatement_returns403() throws Exception {
        long ana = registerCustomer();
        String location = requestStatement(ana, openAccount(ana));
        pollUntilDone(ana, location);
        long eva = registerCustomer();

        mockMvc.perform(get(location).with(asCustomer(eva)))
                .andExpect(status().isForbidden());
    }

    @Test
    void read_asAdmin_returns200() throws Exception {
        long ana = registerCustomer();
        String location = requestStatement(ana, openAccount(ana));
        pollUntilDone(ana, location);

        mockMvc.perform(get(location).with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"));
    }

    @Test
    void read_unknownStatement_asAdmin_returns404() throws Exception {
        mockMvc.perform(get("/api/statements/{id}", Long.MAX_VALUE).with(asAdmin()))
                .andExpect(status().isNotFound());
    }

    // GET on the collection the statements are posted to (#174): newest first, page by page
    @Test
    void list_threeStatements_pagesNewestFirst() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        YearMonth month = YearMonth.now(ZoneOffset.UTC);
        long oldest = savePending(iban, month.minusMonths(2)).getId();
        long middle = savePending(iban, month.minusMonths(1)).getId();
        long newest = savePending(iban, month).getId();

        mockMvc.perform(get("/api/accounts/{iban}/statements", iban).param("size", "2").with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].id").value(newest))
                .andExpect(jsonPath("$.content[1].id").value(middle))
                .andExpect(jsonPath("$.content[0].iban").value(iban))
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.page.totalElements").value(3));
        mockMvc.perform(get("/api/accounts/{iban}/statements", iban).param("size", "2").param("page", "1")
                        .with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(oldest));
    }

    @Test
    void list_statementsOfAnotherAccount_areNotListed() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        String other = openAccount(ana);
        long mine = savePending(iban, YearMonth.now(ZoneOffset.UTC)).getId();
        savePending(other, YearMonth.now(ZoneOffset.UTC));

        mockMvc.perform(get("/api/accounts/{iban}/statements", iban).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(mine))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    void list_noStatements_returns200WithAnEmptyPage() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);

        mockMvc.perform(get("/api/accounts/{iban}/statements", iban).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty())
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    @Test
    void list_anotherCustomersAccount_returns403() throws Exception {
        String iban = openAccount(registerCustomer());

        mockMvc.perform(get("/api/accounts/{iban}/statements", iban).with(asCustomer(registerCustomer())))
                .andExpect(status().isForbidden());
    }

    @Test
    void list_withoutToken_returns401() throws Exception {
        String iban = openAccount(registerCustomer());

        mockMvc.perform(get("/api/accounts/{iban}/statements", iban))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void list_asAdmin_returns200() throws Exception {
        String iban = openAccount(registerCustomer());
        long id = savePending(iban, YearMonth.now(ZoneOffset.UTC)).getId();

        mockMvc.perform(get("/api/accounts/{iban}/statements", iban).with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id));
    }

    @Test
    void list_unknownIban_asAdmin_returns404() throws Exception {
        mockMvc.perform(get("/api/accounts/{iban}/statements", "ES0000000000000000000000").with(asAdmin()))
                .andExpect(status().isNotFound());
    }

    // DELETE removes the row: afterwards the statement is not there, as for an id that never was
    @Test
    void delete_ownerReadyStatement_returns204AndItIsGone() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        String location = requestStatement(ana, iban);
        pollUntilDone(ana, location);

        mockMvc.perform(delete(location).with(asCustomer(ana)))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/accounts/{iban}/statements", iban).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());
        mockMvc.perform(get(location).with(asCustomer(ana))).andExpect(status().isForbidden());
        mockMvc.perform(get(location).with(asAdmin())).andExpect(status().isNotFound());
        mockMvc.perform(delete(location).with(asAdmin())).andExpect(status().isNotFound());
    }

    @Test
    void delete_asAdmin_returns204() throws Exception {
        long ana = registerCustomer();
        String location = requestStatement(ana, openAccount(ana));
        pollUntilDone(ana, location);

        mockMvc.perform(delete(location).with(asAdmin()))
                .andExpect(status().isNoContent());
    }

    @Test
    void delete_failedStatement_returns204() throws Exception {
        long ana = registerCustomer();
        Statement failed = saveWithStatus(openAccount(ana), YearMonth.now(ZoneOffset.UTC), StatementStatus.FAILED);

        mockMvc.perform(delete("/api/statements/{id}", failed.getId()).with(asCustomer(ana)))
                .andExpect(status().isNoContent());
    }

    // Its job is about to write the figures: wait until it is READY or FAILED
    @Test
    void delete_pendingStatement_returns409AndKeepsIt() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        Statement pending = savePending(iban, YearMonth.now(ZoneOffset.UTC));

        mockMvc.perform(delete("/api/statements/{id}", pending.getId()).with(asCustomer(ana)))
                .andExpect(status().isConflict());

        assertThat(statementRepository.findById(pending.getId())).isPresent();
    }

    @Test
    void delete_anotherCustomerOrNoToken_returns403Or401AndKeepsIt() throws Exception {
        long ana = registerCustomer();
        Statement failed = saveWithStatus(openAccount(ana), YearMonth.now(ZoneOffset.UTC), StatementStatus.FAILED);

        mockMvc.perform(delete("/api/statements/{id}", failed.getId()).with(asCustomer(registerCustomer())))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/statements/{id}", failed.getId()))
                .andExpect(status().isUnauthorized());

        assertThat(statementRepository.findById(failed.getId())).isPresent();
    }

    private Statement saveWithStatus(String iban, YearMonth month, StatementStatus status) {
        Statement statement = new Statement();
        statement.setAccount(accountRepository.findByIban(iban).orElseThrow());
        statement.setMonth(month.atDay(1));
        statement.setStatus(status);
        return statementRepository.save(statement);
    }

    private Statement savePending(String iban, YearMonth month) {
        Statement statement = new Statement();
        statement.setAccount(accountRepository.findByIban(iban).orElseThrow());
        statement.setMonth(month.atDay(1));
        statement.setStatus(StatementStatus.PENDING);
        return statementRepository.save(statement);
    }

    private String requestStatement(long customerId, String iban) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/accounts/{iban}/statements", iban)
                        .param("month", THIS_MONTH)
                        .with(asCustomer(customerId)))
                .andExpect(status().isAccepted())
                .andReturn();
        return result.getResponse().getHeader("Location");
    }

    // Reads the statement every 100 ms, for 5 s at most, until the job has left PENDING
    private String pollUntilDone(long customerId, String location) throws Exception {
        for (int attempt = 0; attempt < 50; attempt++) {
            String body = mockMvc.perform(get(location).with(asCustomer(customerId)))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            if (!"PENDING".equals(JsonPath.read(body, "$.status"))) {
                return body;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("The statement at " + location + " stayed PENDING");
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
