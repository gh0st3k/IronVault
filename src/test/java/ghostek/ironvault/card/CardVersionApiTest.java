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
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The card reads in two versions (#298): 1.0 with the daily limit as a number, 2.0 with it as {amount, currency}
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CardVersionApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private AccountRepository accountRepository;

    private long ana;
    private String eurIban;
    private long eurCard;

    @BeforeEach
    void issueCard() throws Exception {
        ana = registerCustomer();
        eurIban = openAccount(ana, "EUR");
        eurCard = issue(eurIban);
    }

    // Cards point to accounts, so they go first
    @AfterEach
    void deleteAll() {
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void getById_version2_dailyLimitWithTheCurrencyOfTheAccount_noDeprecation() throws Exception {
        long usdCard = issue(openAccount(ana, "USD"));

        read(asCustomer(ana), "/api/cards/{id}", eurCard, "2.0")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(eurCard))
                .andExpect(jsonPath("$.maskedNumber").isString())
                .andExpect(jsonPath("$.dailyLimit.amount").value(1000.00))
                .andExpect(jsonPath("$.dailyLimit.currency").value("EUR"))
                .andExpect(header().doesNotExist("Deprecation"));
        read(asCustomer(ana), "/api/cards/{id}", usdCard, "2.0")
                .andExpect(jsonPath("$.dailyLimit.currency").value("USD"));
    }

    @Test
    void getById_version1OrNoHeader_dailyLimitIsANumberAndDeprecated() throws Exception {
        read(asCustomer(ana), "/api/cards/{id}", eurCard, "1.0")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dailyLimit").value(1000.00))
                .andExpect(header().exists("Deprecation"));
        read(asCustomer(ana), "/api/cards/{id}", eurCard, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dailyLimit").value(1000.00))
                .andExpect(header().exists("Deprecation"));
    }

    // The ETag of #263 holds in 2.0 too
    @Test
    void getById_version2_hasAnETagAnd304WithIt() throws Exception {
        String etag = read(asCustomer(ana), "/api/cards/{id}", eurCard, "2.0")
                .andExpect(header().exists("ETag"))
                .andReturn().getResponse().getHeader("ETag");

        mockMvc.perform(get("/api/cards/{id}", eurCard)
                        .header("API-Version", "2.0")
                        .header("If-None-Match", etag)
                        .with(asCustomer(ana)))
                .andExpect(status().isNotModified());
    }

    // The two versions are two different bodies: a 1.0 ETag must never earn a 304 in 2.0, nor the other way,
    // and Vary tells a browser cache that the header picks the body (#349)
    @Test
    void getById_theETagOfOneVersion_isA200InTheOther_andVaryNamesTheHeader() throws Exception {
        String v1 = read(asCustomer(ana), "/api/cards/{id}", eurCard, "1.0")
                .andExpect(header().stringValues("Vary", hasItem(containsString("API-Version"))))
                .andReturn().getResponse().getHeader("ETag");
        String v2 = read(asCustomer(ana), "/api/cards/{id}", eurCard, "2.0")
                .andExpect(header().stringValues("Vary", hasItem(containsString("API-Version"))))
                .andReturn().getResponse().getHeader("ETag");
        assertThat(v2).isNotEqualTo(v1);

        mockMvc.perform(get("/api/cards/{id}", eurCard)
                        .header("API-Version", "2.0")
                        .header("If-None-Match", v1)
                        .with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dailyLimit.currency").value("EUR"));
        mockMvc.perform(get("/api/cards/{id}", eurCard)
                        .header("API-Version", "1.0")
                        .header("If-None-Match", v2)
                        .with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dailyLimit").value(1000.00));
        mockMvc.perform(get("/api/cards/{id}", eurCard)
                        .header("API-Version", "1.0")
                        .header("If-None-Match", v1)
                        .with(asCustomer(ana)))
                .andExpect(status().isNotModified());
    }

    @Test
    void bothLists_version2_carryTheMoney() throws Exception {
        read(asCustomer(ana), "/api/accounts/{iban}/cards", eurIban, "2.0")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(eurCard))
                .andExpect(jsonPath("$[0].dailyLimit.currency").value("EUR"))
                .andExpect(header().doesNotExist("Deprecation"));
        read(asCustomer(ana), "/api/customers/{id}/cards", ana, "2.0")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(eurCard))
                .andExpect(jsonPath("$[0].dailyLimit.amount").value(1000.00));
    }

    // 2.0 is never weaker than 1.0
    @Test
    void version2_anotherCustomer403_admin200_noToken401() throws Exception {
        long bob = registerCustomer();

        read(asCustomer(bob), "/api/cards/{id}", eurCard, "2.0").andExpect(status().isForbidden());
        read(asCustomer(bob), "/api/accounts/{iban}/cards", eurIban, "2.0").andExpect(status().isForbidden());
        read(asCustomer(bob), "/api/customers/{id}/cards", ana, "2.0").andExpect(status().isForbidden());
        read(asAdmin(), "/api/cards/{id}", eurCard, "2.0").andExpect(status().isOk());
        read(asAdmin(), "/api/accounts/{iban}/cards", eurIban, "2.0").andExpect(status().isOk());
        read(asAdmin(), "/api/customers/{id}/cards", ana, "2.0").andExpect(status().isOk());
        mockMvc.perform(get("/api/cards/{id}", eurCard).header("API-Version", "2.0"))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions read(RequestPostProcessor caller, String path, Object variable, String version)
            throws Exception {
        var request = get(path, variable).with(caller);
        if (version != null) {
            request.header("API-Version", version);
        }
        return mockMvc.perform(request);
    }

    private long issue(String iban) throws Exception {
        MvcResult card = mockMvc.perform(post("/api/accounts/{iban}/cards", iban).with(asCustomer(ana)))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(card.getResponse().getContentAsString(), "$.id")).longValue();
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
