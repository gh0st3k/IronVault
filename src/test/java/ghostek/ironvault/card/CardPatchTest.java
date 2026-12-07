package ghostek.ironvault.card;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// PATCH /api/cards/{id} with a JSON Patch on the daily limit (#233)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CardPatchTest {

    private static final MediaType JSON_PATCH = MediaType.valueOf("application/json-patch+json");
    private static final long UNKNOWN_ID = 999_999_999L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private AccountRepository accountRepository;

    private long ana;
    private long cardId;

    // Every card starts with a daily limit of 1000.00
    @BeforeEach
    void issueCard() throws Exception {
        ana = registerCustomer();
        String iban = openAccount(ana);
        MvcResult result = mockMvc.perform(post("/api/accounts/{iban}/cards", iban).with(asCustomer(ana)))
                .andExpect(status().isCreated())
                .andReturn();
        cardId = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    // Cards point to accounts, so they go first
    @AfterEach
    void deleteAll() {
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void replaceLimit_ownerOrAdmin_returns204AndShowsTheNewLimit() throws Exception {
        patchCard(asCustomer(ana), cardId, """
                [{"op": "replace", "path": "/dailyLimit", "value": 250.00}]
                """).andExpect(status().isNoContent());
        card().andExpect(jsonPath("$.dailyLimit").value(250.00));

        patchCard(asAdmin(), cardId, """
                [{"op": "replace", "path": "/dailyLimit", "value": 300.00}]
                """).andExpect(status().isNoContent());
        card().andExpect(jsonPath("$.dailyLimit").value(300.00));
    }

    @Test
    void testThenReplace_currentValue_isApplied() throws Exception {
        patchCard(asCustomer(ana), cardId, """
                [{"op": "test", "path": "/dailyLimit", "value": 1000},
                 {"op": "replace", "path": "/dailyLimit", "value": 250.00}]
                """).andExpect(status().isNoContent());

        card().andExpect(jsonPath("$.dailyLimit").value(250.00));
    }

    @Test
    void testThenReplace_anotherValue_returns409AndChangesNothing() throws Exception {
        patchCard(asCustomer(ana), cardId, """
                [{"op": "test", "path": "/dailyLimit", "value": 500.00},
                 {"op": "replace", "path": "/dailyLimit", "value": 250.00}]
                """).andExpect(status().isConflict());

        card().andExpect(jsonPath("$.dailyLimit").value(1000.00));
    }

    @Test
    void replaceLimit_bothEnds_areAccepted() throws Exception {
        for (String limit : new String[]{"1.00", "5000.00"}) {
            patchCard(asCustomer(ana), cardId, """
                    [{"op": "replace", "path": "/dailyLimit", "value": %s}]
                    """.formatted(limit)).andExpect(status().isNoContent());
            card().andExpect(jsonPath("$.dailyLimit").value(Double.parseDouble(limit)));
        }
    }

    @Test
    void replaceLimit_invalidValues_return422AndChangeNothing() throws Exception {
        for (String limit : new String[]{"0.99", "5000.01", "250.005", "\"250.00\""}) {
            patchCard(asCustomer(ana), cardId, """
                    [{"op": "replace", "path": "/dailyLimit", "value": %s}]
                    """.formatted(limit))
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.errors.dailyLimit").exists());
        }
        patchCard(asCustomer(ana), cardId, """
                [{"op": "remove", "path": "/dailyLimit"}]
                """)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors.dailyLimit").value("Daily limit is required"));

        card().andExpect(jsonPath("$.dailyLimit").value(1000.00));
    }

    @Test
    void replaceLimit_inQuotes_saysItMustBeANumber() throws Exception {
        patchCard(asCustomer(ana), cardId, """
                [{"op": "replace", "path": "/dailyLimit", "value": "250.00"}]
                """)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors.dailyLimit").value("Must be a number"));
    }

    // Checked before anything is applied: the whole patch is refused, one error per path. The status has its own endpoint
    @Test
    void patch_statusAndNumber_returns422WithBothPathsAndChangesNothing() throws Exception {
        patchCard(asCustomer(ana), cardId, """
                [{"op": "replace", "path": "/status", "value": "BLOCKED"},
                 {"op": "replace", "path": "/number", "value": "4000000000000000"}]
                """)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors['/status']").exists())
                .andExpect(jsonPath("$.errors['/number']").exists());

        card().andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    // The rule of the status change: another customer is 403, also for an id that does not exist; an admin sees 404
    @Test
    void patch_anotherCustomerOrUnknownId_returns403Or404() throws Exception {
        String body = """
                [{"op": "replace", "path": "/dailyLimit", "value": 250.00}]
                """;
        patchCard(asCustomer(registerCustomer()), cardId, body).andExpect(status().isForbidden());
        patchCard(asCustomer(ana), UNKNOWN_ID, body).andExpect(status().isForbidden());
        patchCard(asAdmin(), UNKNOWN_ID, body).andExpect(status().isNotFound());

        card().andExpect(jsonPath("$.dailyLimit").value(1000.00));
    }

    @Test
    void patch_cancelledCard_returns409() throws Exception {
        setStatus("CANCELLED");

        patchCard(asCustomer(ana), cardId, """
                [{"op": "replace", "path": "/dailyLimit", "value": 250.00}]
                """).andExpect(status().isConflict());
    }

    // Blocked is not final: the limit can still change
    @Test
    void patch_blockedCard_returns204() throws Exception {
        setStatus("BLOCKED");

        patchCard(asCustomer(ana), cardId, """
                [{"op": "replace", "path": "/dailyLimit", "value": 250.00}]
                """).andExpect(status().isNoContent());
        card().andExpect(jsonPath("$.dailyLimit").value(250.00));
    }

    @Test
    void patch_plainJsonContentType_returns415() throws Exception {
        mockMvc.perform(patch("/api/cards/{id}", cardId)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"op\": \"replace\", \"path\": \"/dailyLimit\", \"value\": 250.00}]"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    void patch_operationWithoutOp_returns400() throws Exception {
        patchCard(asCustomer(ana), cardId, """
                [{"path": "/dailyLimit", "value": 250.00}]
                """).andExpect(status().isBadRequest());
    }

    private ResultActions patchCard(RequestPostProcessor caller, long id, String body) throws Exception {
        return mockMvc.perform(patch("/api/cards/{id}", id)
                .with(caller)
                .contentType(JSON_PATCH)
                .content(body));
    }

    private ResultActions card() throws Exception {
        return mockMvc.perform(get("/api/cards/{id}", cardId).with(asCustomer(ana)))
                .andExpect(status().isOk());
    }

    private void setStatus(String newStatus) throws Exception {
        mockMvc.perform(put("/api/cards/{id}/status", cardId)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"%s\"}".formatted(newStatus)))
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
