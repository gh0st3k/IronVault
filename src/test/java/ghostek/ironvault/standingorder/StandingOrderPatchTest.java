package ghostek.ironvault.standingorder;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.transaction.TransactionRepository;
import ghostek.ironvault.transaction.TransferRepository;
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

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// PATCH /api/standing-orders/{id} with a JSON Patch on the amount and the description (#208)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StandingOrderPatchTest {

    private static final MediaType JSON_PATCH = MediaType.valueOf("application/json-patch+json");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StandingOrderJob standingOrderJob;

    @Autowired
    private StandingOrderRepository standingOrderRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private AccountRepository accountRepository;

    private LocalDate today;
    private long ana;
    private String from;
    private String to;
    private long orderId;

    // The order is created on today's day, so the job would pay it today. No order can have a day above 28
    @BeforeEach
    void createOrder() throws Exception {
        today = LocalDate.now(ZoneOffset.UTC);
        assumeTrue(today.getDayOfMonth() <= 28, "no order can have a day above 28");
        ana = registerCustomer();
        from = openAccount(ana);
        to = openAccount(registerCustomer());
        MvcResult result = mockMvc.perform(post("/api/accounts/{iban}/standing-orders", from)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toIban": "%s", "amount": 15.00, "description": "Rent", "dayOfMonth": %d}
                                """.formatted(to, today.getDayOfMonth())))
                .andExpect(status().isCreated())
                .andReturn();
        orderId = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    // Orders and ledger rows point to accounts and transfers: they go first
    @AfterEach
    void deleteAll() {
        standingOrderRepository.deleteAll();
        transactionRepository.deleteAll();
        transferRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void replaceAmount_owner_returns204AndKeepsTheNextRun() throws Exception {
        patchOrder(asCustomer(ana), """
                [{"op": "replace", "path": "/amount", "value": 20.00}]
                """).andExpect(status().isNoContent());

        list().andExpect(jsonPath("$[0].amount").value(20.00))
                .andExpect(jsonPath("$[0].nextRunOn").value(today.toString()));
    }

    @Test
    void testThenReplace_currentValue_isApplied() throws Exception {
        patchOrder(asCustomer(ana), """
                [{"op": "test", "path": "/amount", "value": 15},
                 {"op": "replace", "path": "/amount", "value": 20.00}]
                """).andExpect(status().isNoContent());

        list().andExpect(jsonPath("$[0].amount").value(20.00));
    }

    @Test
    void testThenReplace_anotherValue_returns409AndChangesNothing() throws Exception {
        patchOrder(asCustomer(ana), """
                [{"op": "test", "path": "/amount", "value": 99.00},
                 {"op": "replace", "path": "/amount", "value": 20.00}]
                """).andExpect(status().isConflict());

        list().andExpect(jsonPath("$[0].amount").value(15.00));
    }

    @Test
    void replaceThenRemoveDescription_showsTheTextThenNone() throws Exception {
        patchOrder(asCustomer(ana), """
                [{"op": "replace", "path": "/description", "value": "Rent of the flat"}]
                """).andExpect(status().isNoContent());
        list().andExpect(jsonPath("$[0].description").value("Rent of the flat"));

        patchOrder(asCustomer(ana), """
                [{"op": "remove", "path": "/description"}]
                """).andExpect(status().isNoContent());
        assertThat(standingOrderRepository.findById(orderId).orElseThrow().getDescription()).isNull();
    }

    // Checked before anything is applied: the whole patch is refused, one error per path
    @Test
    void patch_destinationAndDay_returns422WithBothPathsAndChangesNothing() throws Exception {
        patchOrder(asCustomer(ana), """
                [{"op": "replace", "path": "/toIban", "value": "ES7921000813610123456789"},
                 {"op": "replace", "path": "/dayOfMonth", "value": 1}]
                """)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors['/toIban']").exists())
                .andExpect(jsonPath("$.errors['/dayOfMonth']").exists());

        list().andExpect(jsonPath("$[0].toIban").value(to))
                .andExpect(jsonPath("$[0].dayOfMonth").value(today.getDayOfMonth()));
    }

    @Test
    void replaceAmount_invalidValues_return422() throws Exception {
        for (String value : new String[]{"0", "12.345", "\"12.50\""}) {
            patchOrder(asCustomer(ana), """
                    [{"op": "replace", "path": "/amount", "value": %s}]
                    """.formatted(value))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.errors.amount").exists());
        }
        patchOrder(asCustomer(ana), """
                [{"op": "remove", "path": "/amount"}]
                """).andExpect(status().isUnprocessableContent());

        list().andExpect(jsonPath("$[0].amount").value(15.00));
    }

    @Test
    void replaceAmount_inQuotes_saysItMustBeANumber() throws Exception {
        patchOrder(asCustomer(ana), """
                [{"op": "replace", "path": "/amount", "value": "12.50"}]
                """)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors.amount").value("Must be a number"));
    }

    // Only the owner, as when setting one up; an unknown id is not owned either
    @Test
    void patch_adminAnotherCustomerOrUnknownId_returns403() throws Exception {
        String body = """
                [{"op": "replace", "path": "/amount", "value": 20.00}]
                """;
        patchOrder(asAdmin(), body).andExpect(status().isForbidden());
        patchOrder(asCustomer(registerCustomer()), body).andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/standing-orders/{id}", orderId + 1_000_000)
                        .with(asCustomer(ana))
                        .contentType(JSON_PATCH)
                        .content(body))
                .andExpect(status().isForbidden());

        list().andExpect(jsonPath("$[0].amount").value(15.00));
    }

    @Test
    void patch_cancelledOrder_returns409() throws Exception {
        mockMvc.perform(delete("/api/standing-orders/{id}", orderId).with(asCustomer(ana)))
                .andExpect(status().isNoContent());

        patchOrder(asCustomer(ana), """
                [{"op": "replace", "path": "/amount", "value": 20.00}]
                """).andExpect(status().isConflict());
    }

    @Test
    void patch_plainJsonContentType_returns415() throws Exception {
        mockMvc.perform(patch("/api/standing-orders/{id}", orderId)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"op\": \"replace\", \"path\": \"/amount\", \"value\": 20.00}]"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void patch_operationWithoutOp_returns400() throws Exception {
        patchOrder(asCustomer(ana), """
                [{"path": "/amount", "value": 20.00}]
                """).andExpect(status().isBadRequest());
    }

    // The new amount is what the next payment sends
    @Test
    void payDueOrders_afterThePatch_paysTheNewAmount() throws Exception {
        mockMvc.perform(post("/api/accounts/{iban}/deposits", from)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 100.00}"))
                .andExpect(status().isCreated());
        patchOrder(asCustomer(ana), """
                [{"op": "replace", "path": "/amount", "value": 20.00}]
                """).andExpect(status().isNoContent());

        standingOrderJob.payDueOrders();

        assertThat(transferRepository.findAll()).singleElement()
                .satisfies(transfer -> assertThat(transfer.getAmount()).isEqualByComparingTo("20.00"));
    }

    // Fourteen digits before the point: a double no longer holds the cents, so the value of the operation must
    // reach the order without ever being one. Read from the repository: a JSON reader in the test would round too
    @Test
    void replaceAmount_fourteenDigitsBeforeThePoint_isStoredToTheCent() throws Exception {
        patchOrder(asCustomer(ana), """
                [{"op": "replace", "path": "/amount", "value": 99999999999999.99}]
                """).andExpect(status().isNoContent());

        assertThat(standingOrderRepository.findById(orderId).orElseThrow().getAmount())
                .isEqualByComparingTo("99999999999999.99");
    }

    private ResultActions patchOrder(RequestPostProcessor caller, String body) throws Exception {
        return mockMvc.perform(patch("/api/standing-orders/{id}", orderId)
                .with(caller)
                .contentType(JSON_PATCH)
                .content(body));
    }

    private ResultActions list() throws Exception {
        return mockMvc.perform(get("/api/accounts/{iban}/standing-orders", from).with(asCustomer(ana)))
                .andExpect(status().isOk());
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
