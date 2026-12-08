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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// GET /api/statements/{id} with Accept: text/csv: the movements of the statement's month as a file (#295).
// app.statements.delay=0s keeps the job fast; it still runs on another thread
@SpringBootTest(properties = "app.statements.delay=0s")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StatementCsvApiTest {

    private static final YearMonth THIS_MONTH = YearMonth.now(ZoneOffset.UTC);
    private static final MediaType CSV = MediaType.valueOf("text/csv");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StatementRepository statementRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private AccountRepository accountRepository;

    private long ana;
    private String iban;

    @BeforeEach
    void openAccount() throws Exception {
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
    void csv_readyStatementWithThreeMovements_headerAndOneLineEachOldestFirst() throws Exception {
        move("deposits", "100", "Salary");
        move("withdrawals", "20.5", "Cash");
        move("deposits", "0.75", "Refund");
        long id = readyStatement();

        String body = csv(asCustomer(ana), id)
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"statement-" + iban + "-" + THIS_MONTH + ".csv\""))
                .andReturn().getResponse().getContentAsString();

        String[] lines = body.split("\r\n");
        assertThat(lines).hasSize(4);
        assertThat(lines[0]).isEqualTo("date,type,description,amount,balance_after");
        assertThat(lines[1]).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z,DEPOSIT,Salary,100.00,100.00");
        assertThat(lines[2]).endsWith(",WITHDRAWAL,Cash,20.50,79.50");
        assertThat(lines[3]).endsWith(",DEPOSIT,Refund,0.75,80.25");
    }

    // RFC 4180: a field with a comma or a quote goes in quotes, and a quote inside is doubled
    @Test
    void csv_descriptionWithACommaAndAQuote_isQuotedAndDoubled() throws Exception {
        move("deposits", "10", "Rent, \\\"May\\\"");
        long id = readyStatement();

        String body = csv(asCustomer(ana), id).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(body.split("\r\n")[1]).endsWith(",DEPOSIT,\"Rent, \"\"May\"\"\",10.00,10.00");
    }

    // CSV injection: a spreadsheet runs a field that starts with "=" as a formula, and the sender of a transfer
    // writes the description the receiver sees. A leading ' keeps it plain text, and the RFC 4180 quoting still applies
    @Test
    void csv_descriptionThatLooksLikeAFormula_getsAQuoteMarkInFront() throws Exception {
        move("deposits", "10", "=HYPERLINK(\\\"http://example.com\\\",\\\"x\\\")");
        long id = readyStatement();

        String body = csv(asCustomer(ana), id).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(body.split("\r\n")[1])
                .endsWith(",DEPOSIT,\"'=HYPERLINK(\"\"http://example.com\"\",\"\"x\"\")\",10.00,10.00");
    }

    @Test
    void csv_descriptionStartingWithAnAt_getsAQuoteMark_aNormalOneIsUnchanged() throws Exception {
        move("deposits", "10", "@home");
        move("deposits", "5", "Groceries");
        long id = readyStatement();

        String[] lines = csv(asCustomer(ana), id).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString().split("\r\n");

        assertThat(lines[1]).endsWith(",DEPOSIT,'@home,10.00,10.00");
        assertThat(lines[2]).endsWith(",DEPOSIT,Groceries,5.00,15.00");
    }

    @Test
    void csv_pendingStatement_returns409() throws Exception {
        Statement pending = saveWithStatus(iban, THIS_MONTH, StatementStatus.PENDING);

        csv(asCustomer(ana), pending.getId()).andExpect(status().isConflict());
    }

    @Test
    void csv_anotherCustomer403_admin200_noToken401() throws Exception {
        move("deposits", "10", "Salary");
        long id = readyStatement();

        csv(asCustomer(registerCustomer()), id).andExpect(status().isForbidden());
        csv(asAdmin(), id).andExpect(status().isOk());
        mockMvc.perform(get("/api/statements/{id}", id).accept(CSV)).andExpect(status().isUnauthorized());
    }

    // JSON answers as before in both versions; a format the API does not produce is 406
    @Test
    void read_jsonInBothVersionsStillWorks_xmlIs406() throws Exception {
        move("deposits", "10", "Salary");
        long id = readyStatement();

        mockMvc.perform(get("/api/statements/{id}", id).accept(MediaType.APPLICATION_JSON).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.closingBalance").value(10.00));
        mockMvc.perform(get("/api/statements/{id}", id).header("API-Version", "1.0").with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.closingBalance").value(10.00));
        mockMvc.perform(get("/api/statements/{id}", id).header("API-Version", "2.0").with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.closingBalance.currency").value("EUR"));
        mockMvc.perform(get("/api/statements/{id}", id).accept(MediaType.APPLICATION_XML).with(asCustomer(ana)))
                .andExpect(status().isNotAcceptable());
    }

    private ResultActions csv(RequestPostProcessor caller, long id) throws Exception {
        return mockMvc.perform(get("/api/statements/{id}", id).accept(CSV).with(caller));
    }

    private void move(String kind, String amount, String description) throws Exception {
        mockMvc.perform(post("/api/accounts/{iban}/" + kind, iban)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": %s, \"description\": \"%s\"}".formatted(amount, description)))
                .andExpect(status().isCreated());
    }

    // Asks for this month's statement and reads it every 100 ms, for 5 s at most, until the job made it READY
    private long readyStatement() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/accounts/{iban}/statements", iban)
                        .param("month", THIS_MONTH.toString())
                        .with(asCustomer(ana)))
                .andExpect(status().isAccepted())
                .andReturn();
        long id = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
        for (int attempt = 0; attempt < 50; attempt++) {
            if (statementRepository.findById(id).orElseThrow().getStatus() == StatementStatus.READY) {
                return id;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Statement " + id + " never became READY");
    }

    private Statement saveWithStatus(String iban, YearMonth month, StatementStatus status) {
        Statement statement = new Statement();
        statement.setAccount(accountRepository.findByIban(iban).orElseThrow());
        statement.setMonth(month.atDay(1));
        statement.setStatus(status);
        return statementRepository.save(statement);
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
