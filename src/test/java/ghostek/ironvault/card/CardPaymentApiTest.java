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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// POST /api/cards/{id}/payments: a card pays from its account, within its daily limit (#252)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CardPaymentApiTest {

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

    private long ana;
    private String iban;
    private long cardId;

    // Ana has 100.00 in her account and one card with the default limit of 1000.00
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

    @Test
    void pay_owner_returns201AndTheMoneyLeavesTheAccount() throws Exception {
        MvcResult result = pay(asCustomer(ana), cardId, "25.50", "Cafe Central")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.cardId").value(cardId))
                .andExpect(jsonPath("$.amount").value(25.50))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.merchant").value("Cafe Central"))
                .andExpect(jsonPath("$.transactionId").isNumber())
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andReturn();
        String body = result.getResponse().getContentAsString();
        long paymentId = ((Number) JsonPath.read(body, "$.id")).longValue();
        String location = result.getResponse().getHeader("Location");
        assertThat(location).endsWith("/api/cards/" + cardId + "/payments/" + paymentId);

        balanceIs("74.50");
        mockMvc.perform(get("/api/accounts/{iban}/transactions", iban).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].type").value("CARD_PAYMENT"))
                .andExpect(jsonPath("$.content[0].description").value("Cafe Central"))
                .andExpect(jsonPath("$.content[0].balanceAfter").value(74.50));
        mockMvc.perform(get(location).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(paymentId))
                .andExpect(jsonPath("$.merchant").value("Cafe Central"));
        mockMvc.perform(get("/api/ledger-check").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consistent").value(true));
    }

    // Exactly the limit is allowed; one cent more is not, and the detail says what is left
    @Test
    void pay_dailyLimit_allowsExactlyTheLimitAndNoMore() throws Exception {
        setLimit("50.00");

        pay(asCustomer(ana), cardId, "30.00", "Shop").andExpect(status().isCreated());
        pay(asCustomer(ana), cardId, "20.01", "Shop")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("20.00")));
        balanceIs("70.00");
        pay(asCustomer(ana), cardId, "20.00", "Shop").andExpect(status().isCreated());
        pay(asCustomer(ana), cardId, "0.01", "Shop").andExpect(status().isConflict());
        balanceIs("50.00");
    }

    // The first payment of a day adds to zero, not to null
    @Test
    void paidSince_noPaymentYet_isZero() {
        OffsetDateTime startOfToday = LocalDate.now(ZoneOffset.UTC).atStartOfDay().atOffset(ZoneOffset.UTC);

        assertThat(cardPaymentRepository.sumPaidSince(cardId, startOfToday)).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void pay_yesterdaysPayments_doNotCountToday() throws Exception {
        setLimit("50.00");
        pay(asCustomer(ana), cardId, "50.00", "Shop").andExpect(status().isCreated());
        jdbcTemplate.update("update card_payments set created_at = created_at - interval '1 day' where card_id = ?",
                cardId);

        mockMvc.perform(post("/api/accounts/{iban}/deposits", iban)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 50.00}"))
                .andExpect(status().isCreated());
        pay(asCustomer(ana), cardId, "50.00", "Shop").andExpect(status().isCreated());
    }

    @Test
    void pay_blockedCancelledOrExpiredCard_returns409AndTheMoneyStays() throws Exception {
        long blocked = issue(ana, iban);
        setStatus(blocked, "BLOCKED");
        long cancelled = issue(ana, iban);
        setStatus(cancelled, "CANCELLED");
        long expired = issue(ana, iban);
        jdbcTemplate.update("update cards set expiry_date = ? where id = ?",
                LocalDate.now(ZoneOffset.UTC).minusDays(1), expired);

        pay(asCustomer(ana), blocked, "10.00", "Shop")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("BLOCKED")));
        pay(asCustomer(ana), cancelled, "10.00", "Shop").andExpect(status().isConflict());
        pay(asCustomer(ana), expired, "10.00", "Shop")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("expired")));
        balanceIs("100.00");
    }

    @Test
    void pay_moreThanTheAccountHas_returns422AndWritesNothing() throws Exception {
        pay(asCustomer(ana), cardId, "100.01", "Shop").andExpect(status().isUnprocessableContent());

        balanceIs("100.00");
        assertThat(cardPaymentRepository.count()).isZero();
    }

    @Test
    void pay_frozenAccount_returns409() throws Exception {
        mockMvc.perform(put("/api/accounts/{iban}/status", iban)
                        .with(asAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"FROZEN\"}"))
                .andExpect(status().isOk());

        pay(asCustomer(ana), cardId, "10.00", "Shop").andExpect(status().isConflict());
        assertThat(cardPaymentRepository.count()).isZero();
    }

    // Moving money is for the owner only, as every movement
    @Test
    void pay_adminAnotherCustomerOrNoToken_returns403Or401() throws Exception {
        pay(asAdmin(), cardId, "10.00", "Shop").andExpect(status().isForbidden());
        pay(asCustomer(registerCustomer()), cardId, "10.00", "Shop").andExpect(status().isForbidden());
        mockMvc.perform(post("/api/cards/{id}/payments", cardId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 10.00, \"merchant\": \"Shop\"}"))
                .andExpect(status().isUnauthorized());
        balanceIs("100.00");
    }

    @Test
    void pay_invalidBody_returns400WithTheField() throws Exception {
        for (String amount : new String[]{"0", "1.005", "null"}) {
            pay(asCustomer(ana), cardId, amount, "Shop")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.amount").exists());
        }
        pay(asCustomer(ana), cardId, "10.00", " ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.merchant").exists());
    }

    @Test
    void read_adminOtherCustomerOtherCardOrUnknown() throws Exception {
        String location = pay(asCustomer(ana), cardId, "10.00", "Shop")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");
        long paymentId = Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
        long otherCard = issue(ana, iban);

        mockMvc.perform(get(location).with(asAdmin())).andExpect(status().isOk());
        mockMvc.perform(get(location).with(asCustomer(registerCustomer()))).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/cards/{id}/payments/{paymentId}", otherCard, paymentId).with(asCustomer(ana)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/cards/{id}/payments/{paymentId}", cardId, Long.MAX_VALUE).with(asCustomer(ana)))
                .andExpect(status().isNotFound());
    }

    // Newest first by id, whatever sort the client sends
    @Test
    void list_threePayments_newestFirstInPages() throws Exception {
        long first = paymentId(pay(asCustomer(ana), cardId, "10.00", "First"));
        long second = paymentId(pay(asCustomer(ana), cardId, "5.00", "Second"));
        long third = paymentId(pay(asCustomer(ana), cardId, "20.00", "Third"));

        mockMvc.perform(get("/api/cards/{id}/payments", cardId).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(3))
                .andExpect(jsonPath("$.content[0].id").value(third))
                .andExpect(jsonPath("$.content[1].id").value(second))
                .andExpect(jsonPath("$.content[2].id").value(first))
                .andExpect(jsonPath("$.content[0].currency").value("EUR"))
                .andExpect(jsonPath("$.page.totalElements").value(3));
        mockMvc.perform(get("/api/cards/{id}/payments", cardId).param("size", "2").with(asCustomer(ana)))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].id").value(third));
        mockMvc.perform(get("/api/cards/{id}/payments", cardId).param("size", "2").param("page", "1")
                        .with(asCustomer(ana)))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(first));
        mockMvc.perform(get("/api/cards/{id}/payments", cardId).param("sort", "amount,asc").with(asCustomer(ana)))
                .andExpect(jsonPath("$.content[0].id").value(third))
                .andExpect(jsonPath("$.content[2].id").value(first));
    }

    @Test
    void list_cardWithoutPayments_returnsAnEmptyPage() throws Exception {
        mockMvc.perform(get("/api/cards/{id}/payments", cardId).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    @Test
    void list_paymentsOfAnotherCardOfTheSameAccount_areNotListed() throws Exception {
        long otherCard = issue(ana, iban);
        pay(asCustomer(ana), otherCard, "10.00", "Other").andExpect(status().isCreated());
        long mine = paymentId(pay(asCustomer(ana), cardId, "5.00", "Mine"));

        mockMvc.perform(get("/api/cards/{id}/payments", cardId).with(asCustomer(ana)))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(mine));
    }

    @Test
    void list_adminOtherCustomerNoTokenOrUnknownCard() throws Exception {
        pay(asCustomer(ana), cardId, "10.00", "Shop").andExpect(status().isCreated());

        mockMvc.perform(get("/api/cards/{id}/payments", cardId).with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
        mockMvc.perform(get("/api/cards/{id}/payments", cardId).with(asCustomer(registerCustomer())))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/cards/{id}/payments", cardId)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/cards/{id}/payments", Long.MAX_VALUE).with(asAdmin()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/cards/{id}/payments", Long.MAX_VALUE).with(asCustomer(ana)))
                .andExpect(status().isForbidden());
    }

    // The payments were made: cancelling the card does not hide them
    @Test
    void list_cancelledCard_keepsItsPayments() throws Exception {
        pay(asCustomer(ana), cardId, "10.00", "Shop").andExpect(status().isCreated());
        setStatus(cardId, "CANCELLED");

        mockMvc.perform(get("/api/cards/{id}/payments", cardId).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
    }

    private static long paymentId(ResultActions payment) throws Exception {
        String body = payment.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private ResultActions pay(RequestPostProcessor caller, long card, String amount, String merchant)
            throws Exception {
        return mockMvc.perform(post("/api/cards/{id}/payments", card)
                .with(caller)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": %s, \"merchant\": \"%s\"}".formatted(amount, merchant)));
    }

    private void balanceIs(String expected) throws Exception {
        mockMvc.perform(get("/api/accounts/{iban}", iban).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(Double.parseDouble(expected)));
    }

    private void setLimit(String limit) throws Exception {
        mockMvc.perform(patch("/api/cards/{id}", cardId)
                        .with(asCustomer(ana))
                        .contentType(JSON_PATCH)
                        .content("[{\"op\": \"replace\", \"path\": \"/dailyLimit\", \"value\": %s}]".formatted(limit)))
                .andExpect(status().isNoContent());
    }

    private void setStatus(long card, String newStatus) throws Exception {
        mockMvc.perform(put("/api/cards/{id}/status", card)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"%s\"}".formatted(newStatus)))
                .andExpect(status().isOk());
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
