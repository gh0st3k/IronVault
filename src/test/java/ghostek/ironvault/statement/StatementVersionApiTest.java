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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The statement in versions 1.0 and 2.0 (#259): in 2.0 the four figures travel with their currency
@SpringBootTest(properties = "app.statements.delay=0s")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StatementVersionApiTest {

    private static final String THIS_MONTH = YearMonth.now(ZoneOffset.UTC).toString();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StatementRepository statementRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private AccountRepository accountRepository;

    @AfterEach
    void deleteAll() {
        statementRepository.deleteAll();
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
    }

    // A real statement built by the job from three movements
    @Test
    void read_version2_readyStatementInEur_figuresAsMoneyWithoutDeprecation() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana, "EUR");
        move(ana, iban, "deposits", "100.00");
        move(ana, iban, "deposits", "50.00");
        move(ana, iban, "withdrawals", "30.00");
        String location = requestStatement(ana, iban);
        pollUntilDone(ana, location);

        read(location, "2.0", asCustomer(ana))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Deprecation"))
                .andExpect(jsonPath("$.iban").value(iban))
                .andExpect(jsonPath("$.month").value(THIS_MONTH))
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.movementCount").value(3))
                .andExpect(jsonPath("$.openingBalance.amount").value(0.0))
                .andExpect(jsonPath("$.openingBalance.currency").value("EUR"))
                .andExpect(jsonPath("$.closingBalance.amount").value(120.0))
                .andExpect(jsonPath("$.closingBalance.currency").value("EUR"))
                .andExpect(jsonPath("$.totalIn.amount").value(150.0))
                .andExpect(jsonPath("$.totalIn.currency").value("EUR"))
                .andExpect(jsonPath("$.totalOut.amount").value(30.0))
                .andExpect(jsonPath("$.totalOut.currency").value("EUR"));
    }

    // 1.0, asked for or by default, answers as before, with the deprecation headers
    @Test
    void read_version1OrNoHeader_figuresAreNumbersWithDeprecation() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana, "EUR");
        Statement ready = saveReady(iban);

        for (String version : new String[]{"1.0", null}) {
            read("/api/statements/" + ready.getId(), version, asCustomer(ana))
                    .andExpect(status().isOk())
                    .andExpect(header().exists("Deprecation"))
                    .andExpect(jsonPath("$.closingBalance").value(250.0))
                    .andExpect(jsonPath("$.openingBalance").value(100.0))
                    .andExpect(jsonPath("$.totalIn").value(200.0))
                    .andExpect(jsonPath("$.totalOut").value(50.0));
        }
    }

    @Test
    void read_version2_accountInUsd_figuresInUsd() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana, "USD");
        Statement ready = saveReady(iban);

        read("/api/statements/" + ready.getId(), "2.0", asCustomer(ana))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openingBalance.currency").value("USD"))
                .andExpect(jsonPath("$.closingBalance.currency").value("USD"))
                .andExpect(jsonPath("$.totalIn.currency").value("USD"))
                .andExpect(jsonPath("$.totalOut.currency").value("USD"));
    }

    // No figures yet: the keys are left out, not sent as a Money with a null amount
    @Test
    void read_version2_pendingStatement_leavesTheFiguresOut() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana, "EUR");
        Statement pending = saveWithStatus(iban, StatementStatus.PENDING);

        read("/api/statements/" + pending.getId(), "2.0", asCustomer(ana))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.openingBalance").doesNotExist())
                .andExpect(jsonPath("$.closingBalance").doesNotExist())
                .andExpect(jsonPath("$.totalIn").doesNotExist())
                .andExpect(jsonPath("$.totalOut").doesNotExist());
    }

    @Test
    void list_version2_figuresAsMoney_version1_numbers() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana, "EUR");
        saveReady(iban);
        String list = "/api/accounts/" + iban + "/statements";

        read(list, "2.0", asCustomer(ana))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Deprecation"))
                .andExpect(jsonPath("$.content[0].closingBalance.amount").value(250.0))
                .andExpect(jsonPath("$.content[0].closingBalance.currency").value("EUR"))
                .andExpect(jsonPath("$.page.totalElements").value(1));
        read(list, "1.0", asCustomer(ana))
                .andExpect(status().isOk())
                .andExpect(header().exists("Deprecation"))
                .andExpect(jsonPath("$.content[0].closingBalance").value(250.0));
    }

    // The access rules of 1.0 hold in 2.0
    @Test
    void version2_accessRules() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana, "EUR");
        String one = "/api/statements/" + saveReady(iban).getId();
        String list = "/api/accounts/" + iban + "/statements";
        long other = registerCustomer();

        for (String path : new String[]{one, list}) {
            read(path, "2.0", asCustomer(other)).andExpect(status().isForbidden());
            read(path, "2.0", asAdmin()).andExpect(status().isOk());
            mockMvc.perform(get(path).header("API-Version", "2.0")).andExpect(status().isUnauthorized());
        }
    }

    private ResultActions read(String path, String version, RequestPostProcessor caller) throws Exception {
        MockHttpServletRequestBuilder request = get(path).with(caller);
        if (version != null) {
            request.header("API-Version", version);
        }
        return mockMvc.perform(request);
    }

    private Statement saveReady(String iban) {
        Statement statement = new Statement();
        statement.setAccount(accountRepository.findByIban(iban).orElseThrow());
        statement.setMonth(YearMonth.now(ZoneOffset.UTC).atDay(1));
        statement.setStatus(StatementStatus.READY);
        statement.setOpeningBalance(new BigDecimal("100.00"));
        statement.setClosingBalance(new BigDecimal("250.00"));
        statement.setTotalIn(new BigDecimal("200.00"));
        statement.setTotalOut(new BigDecimal("50.00"));
        statement.setMovementCount(3);
        statement.setReadyAt(OffsetDateTime.now(ZoneOffset.UTC));
        return statementRepository.save(statement);
    }

    private Statement saveWithStatus(String iban, StatementStatus status) {
        Statement statement = new Statement();
        statement.setAccount(accountRepository.findByIban(iban).orElseThrow());
        statement.setMonth(YearMonth.now(ZoneOffset.UTC).atDay(1));
        statement.setStatus(status);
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
    private void pollUntilDone(long customerId, String location) throws Exception {
        for (int attempt = 0; attempt < 50; attempt++) {
            String body = mockMvc.perform(get(location).with(asCustomer(customerId)))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            if (!"PENDING".equals(JsonPath.read(body, "$.status"))) {
                return;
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

    private String openAccount(long customerId, String currency) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/customers/{id}/accounts", customerId)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"CHECKING\", \"currency\": \"%s\"}".formatted(currency)))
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
