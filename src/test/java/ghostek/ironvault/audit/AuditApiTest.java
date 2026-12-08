package ghostek.ironvault.audit;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.account.AccountRepository;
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

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// GET /api/audit-log against a real PostgreSQL. The lines are saved here directly: no transfer is made, so the
// listener adds nothing of its own
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuditApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuditEntryRepository auditEntryRepository;

    @Autowired
    private AccountRepository accountRepository;

    private long nextTransferId = 1_000_000;

    // Other test classes make transfers, and their audit lines are written a moment later on another thread:
    // start every test from an empty log too, so the counts below never depend on which class ran before
    @BeforeEach
    void startWithAnEmptyLog() {
        auditEntryRepository.deleteAll();
    }

    @AfterEach
    void deleteAll() {
        auditEntryRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void list_asAdmin_returns200NewestFirst() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);
        String to = openAccount(ana);
        AuditEntry older = auditEntry(from, to, "10.00");
        AuditEntry newer = auditEntry(from, to, "20.00");

        mockMvc.perform(get("/api/audit-log").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(newer.getId()))
                .andExpect(jsonPath("$.content[0].transferId").value(newer.getTransferId()))
                .andExpect(jsonPath("$.content[0].fromIban").value(from))
                .andExpect(jsonPath("$.content[0].toIban").value(to))
                .andExpect(jsonPath("$.content[0].amount").value(20.00))
                .andExpect(jsonPath("$.content[0].currency").value("EUR"))
                .andExpect(jsonPath("$.content[0].completedAt").isNotEmpty())
                .andExpect(jsonPath("$.content[0].recordedAt").isNotEmpty())
                .andExpect(jsonPath("$.content[1].id").value(older.getId()))
                .andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$.page.number").value(0));
    }

    @Test
    void list_pageOfOne_returnsOneLineAndTheTotals() throws Exception {
        long ana = registerCustomer();
        String from = openAccount(ana);
        String to = openAccount(ana);
        auditEntry(from, to, "10.00");
        AuditEntry newer = auditEntry(from, to, "20.00");

        mockMvc.perform(get("/api/audit-log").param("page", "0").param("size", "1").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(newer.getId()))
                .andExpect(jsonPath("$.page.size").value(1))
                .andExpect(jsonPath("$.page.totalElements").value(2));
    }

    @Test
    void list_asCustomer_returns403() throws Exception {
        long ana = registerCustomer();

        mockMvc.perform(get("/api/audit-log").with(asCustomer(ana)))
                .andExpect(status().isForbidden());
    }

    @Test
    void list_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/audit-log"))
                .andExpect(status().isUnauthorized());
    }

    // Three accounts and one line each way round the circle: A to B, B to C, C to A
    @Test
    void list_byIban_returnsTheLinesThatAccountSentOrReceived() throws Exception {
        long ana = registerCustomer();
        String a = openAccount(ana);
        String b = openAccount(ana);
        String c = openAccount(ana);
        AuditEntry aToB = auditEntry(a, b, "10.00");
        AuditEntry bToC = auditEntry(b, c, "20.00");
        AuditEntry cToA = auditEntry(c, a, "30.00");

        mockMvc.perform(get("/api/audit-log").param("iban", a).with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id").value(contains(cToA.getId().intValue(), aToB.getId().intValue())))
                .andExpect(jsonPath("$.page.totalElements").value(2));
        mockMvc.perform(get("/api/audit-log").param("iban", b).with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id").value(contains(bToC.getId().intValue(), aToB.getId().intValue())));
    }

    // An IBAN as people write it, in groups of four and in lower case, finds the same lines (#351)
    @Test
    void list_byIbanWithSpacesInLowerCase_returnsTheSameLines() throws Exception {
        long ana = registerCustomer();
        String a = openAccount(ana);
        String b = openAccount(ana);
        AuditEntry aToB = auditEntry(a, b, "10.00");
        AuditEntry bToA = auditEntry(b, a, "20.00");
        String typed = a.toLowerCase(Locale.ROOT).replaceAll("(.{4})(?!$)", "$1 ");

        mockMvc.perform(get("/api/audit-log").param("iban", typed).with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id").value(contains(bToA.getId().intValue(), aToB.getId().intValue())))
                .andExpect(jsonPath("$.page.totalElements").value(2));
    }

    @Test
    void list_byIbanPageOfOne_returnsOneLineAndTheTotals() throws Exception {
        long ana = registerCustomer();
        String a = openAccount(ana);
        String b = openAccount(ana);
        String c = openAccount(ana);
        auditEntry(a, b, "10.00");
        auditEntry(b, c, "20.00");
        auditEntry(c, a, "30.00");

        mockMvc.perform(get("/api/audit-log").param("iban", a).param("size", "1").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.page.totalPages").value(2));
    }

    // The account is not looked up: an IBAN no line has is an empty page, not a 404
    @Test
    void list_byIbanInNoLine_returnsAnEmptyPage() throws Exception {
        long ana = registerCustomer();
        auditEntry(openAccount(ana), openAccount(ana), "10.00");

        mockMvc.perform(get("/api/audit-log").param("iban", "ES0000000000000000000000").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());
    }

    // What the web app sends: no iban, or an empty one, gives every line as before
    @Test
    void list_withoutOrWithABlankIban_returnsEveryLine() throws Exception {
        long ana = registerCustomer();
        String a = openAccount(ana);
        String b = openAccount(ana);
        String c = openAccount(ana);
        auditEntry(a, b, "10.00");
        auditEntry(b, c, "20.00");
        auditEntry(c, a, "30.00");

        mockMvc.perform(get("/api/audit-log").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(3));
        mockMvc.perform(get("/api/audit-log").param("iban", "").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(3));
    }

    // Owning the account does not open the log: it stays for administrators
    @Test
    void list_byIbanAsItsOwner_returns403() throws Exception {
        long ana = registerCustomer();
        String a = openAccount(ana);

        mockMvc.perform(get("/api/audit-log").param("iban", a).with(asCustomer(ana)))
                .andExpect(status().isForbidden());
    }

    // transfer_id has no foreign key, so any unused id will do
    private AuditEntry auditEntry(String from, String to, String amount) {
        AuditEntry entry = new AuditEntry();
        entry.setTransferId(nextTransferId++);
        entry.setFromIban(from);
        entry.setToIban(to);
        entry.setAmount(new BigDecimal(amount));
        entry.setCurrency(AccountCurrency.EUR);
        entry.setCompletedAt(OffsetDateTime.now(ZoneOffset.UTC));
        return auditEntryRepository.save(entry);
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
