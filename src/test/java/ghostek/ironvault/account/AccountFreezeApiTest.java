package ghostek.ironvault.account;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.card.CardRepository;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// An administrator freezes and unfreezes accounts; while frozen, no money moves in or out
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountFreezeApiTest {

    // Valid IBAN with our bank code that no account has
    private static final String UNKNOWN_IBAN = Iban.generate(9_999_999_999L);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private AccountRepository accountRepository;

    @AfterEach
    void deleteAll() {
        cardRepository.deleteAll();
        transactionRepository.deleteAll();
        transferRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void freeze_asAdmin_returns200AndNoMoneyMovesUntilUnfrozen() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String frozen = openAccount(ana);
        String other = openAccount(bea);
        deposit(ana, frozen, "100.00").andExpect(status().isCreated());
        deposit(bea, other, "100.00").andExpect(status().isCreated());

        changeStatus(asAdmin(), frozen, "FROZEN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.iban").value(frozen))
                .andExpect(jsonPath("$.status").value("FROZEN"))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());

        deposit(ana, frozen, "10.00").andExpect(status().isConflict());
        mockMvc.perform(post("/api/accounts/{iban}/withdrawals", frozen)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 10.00}"))
                .andExpect(status().isConflict());
        transfer(ana, frozen, other).andExpect(status().isConflict());
        transfer(bea, other, frozen).andExpect(status().isConflict());
        mockMvc.perform(post("/api/accounts/{iban}/cards", frozen).with(asCustomer(ana)))
                .andExpect(status().isConflict());

        changeStatus(asAdmin(), frozen, "ACTIVE")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        deposit(ana, frozen, "10.00")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.balanceAfter").value(110.00));
    }

    // PUT sets the whole state: the same status again changes nothing and answers the same
    @Test
    void freeze_twice_returns200Again() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);

        changeStatus(asAdmin(), iban, "FROZEN").andExpect(status().isOk());
        changeStatus(asAdmin(), iban, "FROZEN")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FROZEN"));
    }

    @Test
    void freeze_asOwner_returns403() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);

        changeStatus(asCustomer(ana), iban, "FROZEN").andExpect(status().isForbidden());
    }

    @Test
    void freeze_closedAccount_returns409() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        mockMvc.perform(delete("/api/accounts/{iban}", iban).with(asCustomer(ana)))
                .andExpect(status().isNoContent());

        changeStatus(asAdmin(), iban, "FROZEN").andExpect(status().isConflict());
        changeStatus(asAdmin(), iban, "ACTIVE").andExpect(status().isConflict());
    }

    // While frozen nothing about the account changes, closing included: the administrator unfreezes it first (#173)
    @Test
    void close_frozenAccount_returns409ForOwnerAndAdmin_andKeepsItFrozenWithItsCards() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        mockMvc.perform(post("/api/accounts/{iban}/cards", iban).with(asCustomer(ana)))
                .andExpect(status().isCreated());
        changeStatus(asAdmin(), iban, "FROZEN").andExpect(status().isOk());

        mockMvc.perform(delete("/api/accounts/{iban}", iban).with(asCustomer(ana)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Account " + iban + " is frozen and cannot be closed"));
        mockMvc.perform(delete("/api/accounts/{iban}", iban).with(asAdmin()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Account " + iban + " is frozen and cannot be closed"));

        mockMvc.perform(get("/api/accounts/{iban}", iban).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FROZEN"));
        mockMvc.perform(get("/api/accounts/{iban}/cards", iban).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("ACTIVE"));
    }

    @Test
    void close_afterUnfreezing_returns204() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        changeStatus(asAdmin(), iban, "FROZEN").andExpect(status().isOk());
        changeStatus(asAdmin(), iban, "ACTIVE").andExpect(status().isOk());

        mockMvc.perform(delete("/api/accounts/{iban}", iban).with(asCustomer(ana)))
                .andExpect(status().isNoContent());
    }

    // Closing a profile needs every account closed (#58), so a frozen one keeps the profile open too
    @Test
    void closeCustomer_withAFrozenAccount_returns409() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        changeStatus(asAdmin(), iban, "FROZEN").andExpect(status().isOk());

        mockMvc.perform(delete("/api/customers/{id}", ana).with(asCustomer(ana)))
                .andExpect(status().isConflict());
    }

    // Closing is DELETE, never this PUT
    @Test
    void changeStatus_toClosedOrUnknownValue_returns400() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);

        changeStatus(asAdmin(), iban, "CLOSED").andExpect(status().isBadRequest());
        changeStatus(asAdmin(), iban, "SLEEPING").andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/accounts/{iban}/status", iban)
                        .with(asAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void freeze_unknownIban_returns404() throws Exception {
        changeStatus(asAdmin(), UNKNOWN_IBAN, "FROZEN").andExpect(status().isNotFound());
    }

    private ResultActions changeStatus(RequestPostProcessor caller, String iban, String status) throws Exception {
        return mockMvc.perform(put("/api/accounts/{iban}/status", iban)
                .with(caller)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\": \"%s\"}".formatted(status)));
    }

    private ResultActions deposit(long customerId, String iban, String amount) throws Exception {
        return mockMvc.perform(post("/api/accounts/{iban}/deposits", iban)
                .with(asCustomer(customerId))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": %s}".formatted(amount)));
    }

    private ResultActions transfer(long customerId, String from, String to) throws Exception {
        return mockMvc.perform(post("/api/transfers")
                .with(asCustomer(customerId))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"fromIban\": \"%s\", \"toIban\": \"%s\", \"amount\": 10.00}".formatted(from, to)));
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
