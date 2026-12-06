package ghostek.ironvault.account;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.isA;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// API versioning (course page 21): the version travels in the API-Version header, 1.0 when it is missing
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountVersioningApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accountRepository;

    @AfterEach
    void deleteAccounts() {
        accountRepository.deleteAll();
    }

    // No header is the default version, 1.0, so Spring adds its deprecation headers too
    @Test
    void getByIban_withoutHeader_returnsTheVersion1Body() throws Exception {
        long customerId = registerCustomer();
        String iban = openAccount(customerId);

        mockMvc.perform(get("/api/accounts/{iban}", iban).with(asCustomer(customerId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.iban").value(iban))
                .andExpect(jsonPath("$.balance").value(isA(Number.class)))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.customerId").value(customerId))
                .andExpect(header().exists("Deprecation"));
    }

    @Test
    void getByIban_version1_returnsTheSameBodyAndTheDeprecationHeaders() throws Exception {
        long customerId = registerCustomer();
        String iban = openAccount(customerId);

        mockMvc.perform(get("/api/accounts/{iban}", iban).with(asCustomer(customerId)).header("API-Version", "1.0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(isA(Number.class)))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(header().exists("Deprecation"))
                .andExpect(header().exists("Sunset"))
                .andExpect(header().string("Link", containsString("https://github.com/gh0st3k/IronVault#api-versions")))
                .andExpect(header().string("Link", containsString("rel=\"sunset\"")));
    }

    // The breaking change of 2.0: balance and currency become one object
    @Test
    void getByIban_version2_returnsTheBalanceAsAnObjectWithoutDeprecation() throws Exception {
        long customerId = registerCustomer();
        String iban = openAccount(customerId);

        mockMvc.perform(get("/api/accounts/{iban}", iban).with(asCustomer(customerId)).header("API-Version", "2.0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.iban").value(iban))
                .andExpect(jsonPath("$.type").value("CHECKING"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.balance.amount").value(0))
                .andExpect(jsonPath("$.balance.currency").value("EUR"))
                .andExpect(jsonPath("$.currency").doesNotExist())
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andExpect(jsonPath("$.customerId").value(customerId))
                .andExpect(header().doesNotExist("Deprecation"));
    }

    @Test
    void getByIban_version2_anotherCustomersAccount_returns403() throws Exception {
        long owner = registerCustomer();
        long other = registerCustomer();
        String iban = openAccount(owner);

        mockMvc.perform(get("/api/accounts/{iban}", iban).with(asCustomer(other)).header("API-Version", "2.0"))
                .andExpect(status().isForbidden());
    }

    // A mapping without a version answers whatever supported version the client asks for
    @Test
    void unversionedEndpoint_version2_answersAsUsual() throws Exception {
        long customerId = registerCustomer();
        openAccount(customerId);

        mockMvc.perform(get("/api/customers/{id}/accounts", customerId)
                        .with(asCustomer(customerId)).header("API-Version", "2.0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void getByIban_unsupportedVersion_returns400Problem() throws Exception {
        long customerId = registerCustomer();
        String iban = openAccount(customerId);

        mockMvc.perform(get("/api/accounts/{iban}", iban).with(asCustomer(customerId)).header("API-Version", "3.0"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void getByIban_versionThatIsNotANumber_returns400Problem() throws Exception {
        long customerId = registerCustomer();
        String iban = openAccount(customerId);

        mockMvc.perform(get("/api/accounts/{iban}", iban).with(asCustomer(customerId)).header("API-Version", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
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
