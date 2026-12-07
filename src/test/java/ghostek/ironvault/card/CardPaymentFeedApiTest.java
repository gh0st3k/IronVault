package ghostek.ironvault.card;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.transaction.TransactionRepository;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// GET /api/cards/{id}/payments/feed: the payments of a card read with a cursor (#278)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CardPaymentFeedApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CardPaymentRepository cardPaymentRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private AccountRepository accountRepository;

    private long ana;
    private String iban;
    private long cardId;

    // Ana has 100.00 in her account and one card
    @BeforeEach
    void issueCard() throws Exception {
        ana = registerCustomer();
        iban = openAccount(ana);
        mockMvc.perform(post("/api/accounts/{iban}/deposits", iban)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 100.00}"))
                .andExpect(status().isCreated());
        cardId = issue(ana, iban);
    }

    // Payments point to cards and movements, movements and cards to accounts
    @AfterEach
    void deleteAll() {
        cardPaymentRepository.deleteAll();
        transactionRepository.deleteAll();
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    // Five payments, two per page: 5 4, then 3 2, then 1 and no cursor
    @Test
    void feed_fivePaymentsTwoAtATime_walksBackToTheOldest() throws Exception {
        List<Long> ids = payTimes(cardId, 5);

        String first = feed(asCustomer(ana), cardId, null, 2)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id").value(contains(id(ids, 4), id(ids, 3))))
                .andExpect(jsonPath("$.data[0].merchant").value("Shop 5"))
                .andExpect(jsonPath("$.nextCursor").value(ids.get(3)))
                .andReturn().getResponse().getContentAsString();
        String second = feed(asCustomer(ana), cardId, cursorOf(first), 2)
                .andExpect(jsonPath("$.data[*].id").value(contains(id(ids, 2), id(ids, 1))))
                .andExpect(jsonPath("$.nextCursor").value(ids.get(1)))
                .andReturn().getResponse().getContentAsString();
        feed(asCustomer(ana), cardId, cursorOf(second), 2)
                .andExpect(jsonPath("$.data[*].id").value(contains(id(ids, 0))))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    // What the cursor is for: a new payment at the top does not shift the next page
    @Test
    void feed_aPaymentMadeBetweenTwoPages_doesNotChangeTheSecond() throws Exception {
        List<Long> ids = payTimes(cardId, 5);
        String first = feed(asCustomer(ana), cardId, null, 2).andReturn().getResponse().getContentAsString();

        payTimes(cardId, 1);

        feed(asCustomer(ana), cardId, cursorOf(first), 2)
                .andExpect(jsonPath("$.data[*].id").value(contains(id(ids, 2), id(ids, 1))));
    }

    @Test
    void feed_anotherCardsPayments_areNeverInIt() throws Exception {
        long otherCard = issue(ana, iban);
        List<Long> ids = payTimes(cardId, 1);
        payTimes(otherCard, 2);

        feed(asCustomer(ana), cardId, null, 20)
                .andExpect(jsonPath("$.data[*].id").value(contains(id(ids, 0))))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    @Test
    void feed_noPayments_returnsAnEmptyListAndNoCursor() throws Exception {
        feed(asCustomer(ana), cardId, null, 20)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    @Test
    void feed_limitOutOfRange_returns400() throws Exception {
        feed(asCustomer(ana), cardId, null, 0).andExpect(status().isBadRequest());
        feed(asCustomer(ana), cardId, null, 101).andExpect(status().isBadRequest());
    }

    @Test
    void feed_anotherCustomer_returns403_anAdmin200() throws Exception {
        payTimes(cardId, 1);

        feed(asCustomer(registerCustomer()), cardId, null, 20).andExpect(status().isForbidden());
        feed(asAdmin(), cardId, null, 20)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    void feed_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/cards/{id}/payments/feed", cardId)).andExpect(status().isUnauthorized());
    }

    @Test
    void feed_unknownCardAsAdmin_returns404() throws Exception {
        feed(asAdmin(), 999_999_999L, null, 20).andExpect(status().isNotFound());
    }

    private ResultActions feed(RequestPostProcessor caller, long card, Long cursor, int limit) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/cards/{id}/payments/feed", card)
                .param("limit", String.valueOf(limit))
                .with(caller);
        if (cursor != null) {
            request.param("cursor", String.valueOf(cursor));
        }
        return mockMvc.perform(request);
    }

    // Each payment is 1.00 at "Shop n", oldest first; returns their ids in that order
    private List<Long> payTimes(long card, int times) throws Exception {
        List<Long> ids = new ArrayList<>();
        for (int i = 1; i <= times; i++) {
            String body = pay(asCustomer(ana), card, "1.00", "Shop " + i)
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            ids.add(((Number) JsonPath.read(body, "$.id")).longValue());
        }
        return ids;
    }

    // jsonPath reads small numbers as Integer; comparing with an int keeps contains() simple
    private static int id(List<Long> ids, int index) {
        return ids.get(index).intValue();
    }

    private static Long cursorOf(String body) {
        return ((Number) JsonPath.read(body, "$.nextCursor")).longValue();
    }

    private ResultActions pay(RequestPostProcessor caller, long card, String amount, String merchant)
            throws Exception {
        return mockMvc.perform(post("/api/cards/{id}/payments", card)
                .with(caller)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": %s, \"merchant\": \"%s\"}".formatted(amount, merchant)));
    }

    private long issue(long customerId, String accountIban) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/accounts/{iban}/cards", accountIban).with(asCustomer(customerId)))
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
