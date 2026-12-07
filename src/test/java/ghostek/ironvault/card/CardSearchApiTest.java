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

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// GET /api/cards: the administrator searches every card of the bank with optional filters (#209)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CardSearchApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private AccountRepository accountRepository;

    private long ana;
    private long first;
    private long blocked;
    private long third;

    // The search covers the whole table, so each test starts from an empty one: three cards of two customers,
    // the second one blocked
    @BeforeEach
    void issueCards() throws Exception {
        cardRepository.deleteAll();
        ana = registerCustomer();
        long bob = registerCustomer();
        first = issue(ana, openAccount(ana));
        blocked = issue(bob, openAccount(bob));
        third = issue(ana, openAccount(ana));
        mockMvc.perform(put("/api/cards/{id}/status", blocked)
                        .with(asCustomer(bob))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"BLOCKED\"}"))
                .andExpect(status().isOk());
    }

    // Cards point to accounts, so they go first
    @AfterEach
    void deleteAll() {
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void search_noFilter_returnsEveryCardInIdOrder() throws Exception {
        mockMvc.perform(get("/api/cards").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id").value(contains((int) first, (int) blocked, (int) third)))
                .andExpect(jsonPath("$.page.totalElements").value(3));
    }

    @Test
    void search_byStatusAndType_combinesTheFilters() throws Exception {
        mockMvc.perform(get("/api/cards").param("status", "BLOCKED").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id").value(contains((int) blocked)));
        mockMvc.perform(get("/api/cards").param("status", "ACTIVE").param("type", "DEBIT").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id").value(contains((int) first, (int) third)));
        mockMvc.perform(get("/api/cards").param("status", "CANCELLED").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());
    }

    @Test
    void search_pages_splitTheCards() throws Exception {
        mockMvc.perform(get("/api/cards").param("size", "2").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id").value(contains((int) first, (int) blocked)))
                .andExpect(jsonPath("$.page.totalPages").value(2));
        mockMvc.perform(get("/api/cards").param("size", "2").param("page", "1").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id").value(contains((int) third)));
    }

    // The order is the bank's, by id, whatever the client asks for
    @Test
    void search_withASort_keepsTheIdOrder() throws Exception {
        mockMvc.perform(get("/api/cards").param("sort", "status,desc").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id").value(contains((int) first, (int) blocked, (int) third)));
    }

    // Only the masked form leaves the server
    @Test
    void search_neverShowsAFullNumber() throws Exception {
        String body = mockMvc.perform(get("/api/cards").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].maskedNumber").value(everyItem(startsWith("**** **** **** "))))
                .andReturn().getResponse().getContentAsString();
        List<String> numbers = cardRepository.findAll().stream().map(Card::getNumber).toList();
        assertThat(numbers).hasSize(3).allSatisfy(number -> assertThat(body).doesNotContain(number));
    }

    @Test
    void search_asCustomer_returns403() throws Exception {
        mockMvc.perform(get("/api/cards").with(asCustomer(ana)))
                .andExpect(status().isForbidden());
    }

    @Test
    void search_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/cards"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void search_unknownStatus_returns400() throws Exception {
        mockMvc.perform(get("/api/cards").param("status", "STOLEN").with(asAdmin()))
                .andExpect(status().isBadRequest());
    }

    private long issue(long customerId, String iban) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/accounts/{iban}/cards", iban).with(asCustomer(customerId)))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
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
