package ghostek.ironvault.card;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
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
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// GET /api/customers/{customerId}/cards: every card of every account of a customer (#243)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CustomerCardsApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private AccountRepository accountRepository;

    // Cards point to accounts, so they go first
    @AfterEach
    void deleteAll() {
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    // Two cards on the first account and one on the second, the second cancelled; Bob's card is not Ana's
    @Test
    void list_threeCardsOnTwoAccounts_inIdOrderWithTheirIbanAndStatus() throws Exception {
        Wallet ana = anaWithThreeCards();

        listCards(asCustomer(ana.customer()), ana.customer())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(contains((int) ana.first(), (int) ana.cancelled(), (int) ana.third())))
                .andExpect(jsonPath("$[*].accountIban").value(contains(ana.firstIban(), ana.firstIban(), ana.secondIban())))
                .andExpect(jsonPath("$[*].status").value(contains("ACTIVE", "CANCELLED", "ACTIVE")))
                .andExpect(jsonPath("$[*].maskedNumber").value(everyItem(startsWith("**** **** **** "))));
    }

    @Test
    void list_customerWithoutCards_returnsAnEmptyList() throws Exception {
        long eva = registerCustomer();
        openAccount(eva);

        listCards(asCustomer(eva), eva)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void list_asAdmin_returnsTheSameCards() throws Exception {
        Wallet ana = anaWithThreeCards();

        listCards(asAdmin(), ana.customer())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id").value(contains((int) ana.first(), (int) ana.cancelled(), (int) ana.third())));
    }

    @Test
    void list_unknownCustomer_asAdmin_returns404() throws Exception {
        listCards(asAdmin(), Long.MAX_VALUE).andExpect(status().isNotFound());
    }

    @Test
    void list_anotherCustomerOrNoToken_returns403Or401() throws Exception {
        Wallet ana = anaWithThreeCards();

        listCards(asCustomer(registerCustomer()), ana.customer()).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/customers/{customerId}/cards", ana.customer()))
                .andExpect(status().isUnauthorized());
    }

    private record Wallet(long customer, String firstIban, String secondIban, long first, long cancelled, long third) {
    }

    private Wallet anaWithThreeCards() throws Exception {
        long ana = registerCustomer();
        String firstIban = openAccount(ana);
        String secondIban = openAccount(ana);
        long first = issue(ana, firstIban);
        long cancelled = issue(ana, firstIban);
        long third = issue(ana, secondIban);
        mockMvc.perform(put("/api/cards/{id}/status", cancelled)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"CANCELLED\"}"))
                .andExpect(status().isOk());
        long bob = registerCustomer();
        issue(bob, openAccount(bob));
        return new Wallet(ana, firstIban, secondIban, first, cancelled, third);
    }

    private ResultActions listCards(RequestPostProcessor caller, long customerId) throws Exception {
        return mockMvc.perform(get("/api/customers/{customerId}/cards", customerId).with(caller));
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
