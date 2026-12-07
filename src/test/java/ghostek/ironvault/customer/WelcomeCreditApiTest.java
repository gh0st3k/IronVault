package ghostek.ironvault.customer;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.card.CardRepository;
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

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Registration through the API with the welcome credit on. The rest of the suite runs with the amount at 0, so
// this class sets the real one
@SpringBootTest(properties = "app.welcome-credit.amount=1000.00")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WelcomeCreditApiTest {

    private static final String PASSWORD = "CorrectHorse42!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private CardRepository cardRepository;

    @AfterEach
    void cleanDatabase() {
        transactionRepository.deleteAll();
        cardRepository.deleteAll();
        accountRepository.deleteAll();
        customerRepository.deleteAll();
    }

    @Test
    void register_newCustomer_getsAnEuroCheckingAccountWithOneThousandAndItsDeposit() throws Exception {
        MvcResult created = register("12345678Z", "ana@example.com").andExpect(status().isCreated()).andReturn();
        long id = ((Number) JsonPath.read(created.getResponse().getContentAsString(), "$.id")).longValue();

        String token = login("ana@example.com");

        String accounts = mockMvc.perform(get("/api/customers/{id}/accounts", id).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].type").value("CHECKING"))
                .andExpect(jsonPath("$[0].currency").value("EUR"))
                .andExpect(jsonPath("$[0].balance").value(1000.00))
                .andReturn().getResponse().getContentAsString();
        String iban = JsonPath.read(accounts, "$[0].iban");

        mockMvc.perform(get("/api/accounts/{iban}/transactions", iban).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].type").value("DEPOSIT"))
                .andExpect(jsonPath("$.content[0].amount").value(1000.00))
                .andExpect(jsonPath("$.content[0].description").value("Welcome credit"));
    }

    @Test
    void ledgerCheck_afterRegistrations_isConsistent() throws Exception {
        register("12345678Z", "ana@example.com").andExpect(status().isCreated());
        register("87654321X", "bruno@example.com").andExpect(status().isCreated());

        mockMvc.perform(get("/api/ledger-check").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consistent").value(true));
    }

    // A registration the service refuses must leave no account or movement behind
    @Test
    void register_refusedWith409_opensNothing() throws Exception {
        register("12345678Z", "ana@example.com").andExpect(status().isCreated());
        long accounts = accountRepository.count();
        long movements = transactionRepository.count();

        register("12345678Z", "other@example.com").andExpect(status().isConflict());

        assertThat(accountRepository.count()).isEqualTo(accounts);
        assertThat(transactionRepository.count()).isEqualTo(movements);
    }

    @Test
    void register_refusedWith400_opensNothing() throws Exception {
        mockMvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON)
                        .content(body("12345678Z", "young@example.com", "2020-01-01")))
                .andExpect(status().isBadRequest());

        assertThat(customerRepository.count()).isZero();
        assertThat(accountRepository.count()).isZero();
        assertThat(transactionRepository.count()).isZero();
    }

    private ResultActions register(String document, String email) throws Exception {
        return mockMvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON)
                .content(body(document, email, "1990-05-17")));
    }

    private String login(String email) throws Exception {
        String response = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.accessToken");
    }

    private static String body(String document, String email, String birthDate) {
        return """
                {
                  "documentType": "DNI",
                  "documentCountry": "ES",
                  "documentNumber": "%s",
                  "password": "%s",
                  "confirmPassword": "%s",
                  "firstName": "Ana",
                  "firstSurname": "Silva",
                  "email": "%s",
                  "phone": "600123123",
                  "address": "Rua Augusta 10, Lisboa",
                  "birthDate": "%s"
                }
                """.formatted(document, PASSWORD, PASSWORD, email, birthDate);
    }
}
