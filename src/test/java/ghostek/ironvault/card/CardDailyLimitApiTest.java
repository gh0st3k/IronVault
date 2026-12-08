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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// GET /api/cards/{id}/daily-limit: what a card can still pay today (#264)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CardDailyLimitApiTest {

    private static final MediaType JSON_PATCH = MediaType.valueOf("application/json-patch+json");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CardPaymentRepository cardPaymentRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private long ana;
    private long cardId;

    // Ana has 500.00 and a card with a limit of 100.00
    @BeforeEach
    void issueCard() throws Exception {
        ana = registerCustomer();
        MvcResult account = mockMvc.perform(post("/api/customers/{id}/accounts", ana)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"CHECKING\", \"currency\": \"EUR\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String iban = JsonPath.read(account.getResponse().getContentAsString(), "$.iban");
        mockMvc.perform(post("/api/accounts/{iban}/deposits", iban)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 500.00}"))
                .andExpect(status().isCreated());
        MvcResult card = mockMvc.perform(post("/api/accounts/{iban}/cards", iban).with(asCustomer(ana)))
                .andExpect(status().isCreated())
                .andReturn();
        cardId = ((Number) JsonPath.read(card.getResponse().getContentAsString(), "$.id")).longValue();
        setLimit("100.00");
    }

    @AfterEach
    void deleteAll() {
        cardPaymentRepository.deleteAll();
        transactionRepository.deleteAll();
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void dailyLimit_noPaymentYet_leftIsTheWholeLimit() throws Exception {
        dailyLimit(asCustomer(ana), cardId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cardId").value(cardId))
                .andExpect(jsonPath("$.dailyLimit").value(100.00))
                .andExpect(jsonPath("$.paidToday").value(0.00))
                .andExpect(jsonPath("$.left").value(100.00))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.day").value(LocalDate.now(ZoneOffset.UTC).toString()));
    }

    // Two decimals in the JSON text, not only the same number
    @Test
    void dailyLimit_twoPaymentsToday_paidIsTheirSumAndLeftTheRest() throws Exception {
        pay("25.50");
        pay("10.00");

        String body = dailyLimit(asCustomer(ana), cardId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paidToday").value(35.50))
                .andExpect(jsonPath("$.left").value(64.50))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).contains("\"paidToday\":35.50", "\"left\":64.50", "\"dailyLimit\":100.00");
    }

    @Test
    void dailyLimit_yesterdaysPayments_doNotCount() throws Exception {
        pay("40.00");
        jdbcTemplate.update("update card_payments set created_at = created_at - interval '1 day' where card_id = ?",
                cardId);

        dailyLimit(asCustomer(ana), cardId)
                .andExpect(jsonPath("$.paidToday").value(0.00))
                .andExpect(jsonPath("$.left").value(100.00));
    }

    // The limit lowered under what was already paid: nothing is left, never a negative number
    @Test
    void dailyLimit_limitLoweredUnderWhatWasPaid_leftIsZero() throws Exception {
        pay("80.00");
        setLimit("50.00");

        String body = dailyLimit(asCustomer(ana), cardId)
                .andExpect(jsonPath("$.dailyLimit").value(50.00))
                .andExpect(jsonPath("$.paidToday").value(80.00))
                .andExpect(jsonPath("$.left").value(0.00))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).contains("\"left\":0.00");
    }

    @Test
    void dailyLimit_adminOtherCustomerUnknownOrNoToken() throws Exception {
        dailyLimit(asAdmin(), cardId).andExpect(status().isOk());
        dailyLimit(asCustomer(registerCustomer()), cardId).andExpect(status().isForbidden());
        dailyLimit(asAdmin(), Long.MAX_VALUE).andExpect(status().isNotFound());
        dailyLimit(asCustomer(ana), Long.MAX_VALUE).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/cards/{id}/daily-limit", cardId)).andExpect(status().isUnauthorized());
    }

    // Two payments of one card at the same moment (#425). The other payment is played by a transaction that holds
    // the card's row, as a payment does, and moves 80.00 paid yesterday into today. The new payment must wait for it
    // and count those 80.00: 30.00 more would pass the limit of 100.00
    @Test
    void pay_whileAnotherPaymentHoldsTheCard_waitsForItAndCountsIt() throws Exception {
        pay("80.00");
        jdbcTemplate.update("update card_payments set created_at = created_at - interval '1 day' where card_id = ?",
                cardId);
        CountDownLatch holding = new CountDownLatch(1);
        CompletableFuture<Void> otherPayment = CompletableFuture.runAsync(() ->
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    jdbcTemplate.queryForObject("select id from cards where id = ? for update", Long.class, cardId);
                    jdbcTemplate.update("update card_payments set created_at = now() where card_id = ?", cardId);
                    holding.countDown();
                    try {
                        Thread.sleep(1000);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }));
        assertThat(holding.await(10, TimeUnit.SECONDS)).isTrue();

        mockMvc.perform(post("/api/cards/{id}/payments", cardId)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 30.00, \"merchant\": \"Shop\"}"))
                .andExpect(status().isConflict());

        otherPayment.get(10, TimeUnit.SECONDS);
        dailyLimit(asCustomer(ana), cardId).andExpect(jsonPath("$.paidToday").value(80.00));
    }

    private ResultActions dailyLimit(RequestPostProcessor caller, long card) throws Exception {
        return mockMvc.perform(get("/api/cards/{id}/daily-limit", card).with(caller));
    }

    private void pay(String amount) throws Exception {
        mockMvc.perform(post("/api/cards/{id}/payments", cardId)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": %s, \"merchant\": \"Shop\"}".formatted(amount)))
                .andExpect(status().isCreated());
    }

    private void setLimit(String limit) throws Exception {
        mockMvc.perform(patch("/api/cards/{id}", cardId)
                        .with(asCustomer(ana))
                        .contentType(JSON_PATCH)
                        .content("[{\"op\": \"replace\", \"path\": \"/dailyLimit\", \"value\": %s}]".formatted(limit)))
                .andExpect(status().isNoContent());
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
