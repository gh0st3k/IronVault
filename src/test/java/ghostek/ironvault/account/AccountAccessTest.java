package ghostek.ironvault.account;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.card.CardAccess;
import ghostek.ironvault.card.CardRepository;
import ghostek.ironvault.card.CardStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Who may reach an account or a card whose owner is not in the path. Two customers, like CustomerAccessTest:
// Ana owns an account with a card, Bea owns nothing of hers
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountAccessTest {

    // Valid IBAN with our bank code, but the sequence is far from reaching this account number
    private static final String UNKNOWN_IBAN = Iban.generate(9_999_999_999L);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private AccountAccess accountAccess;

    @Autowired
    private CardAccess cardAccess;

    private long anaId;
    private long beaId;
    private String anaIban;

    @BeforeEach
    void anaWithAnAccountAndBea() throws Exception {
        anaId = registerCustomer();
        beaId = registerCustomer();
        MvcResult result = mockMvc.perform(post("/api/customers/{customerId}/accounts", anaId)
                        .with(asCustomer(anaId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type": "CHECKING", "currency": "EUR"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        anaIban = JsonPath.read(result.getResponse().getContentAsString(), "$.iban");
    }

    // Cards point to accounts, and the other tests delete accounts and customers: the cards go first
    @AfterEach
    void deleteCardsAndAccounts() {
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void isOwner_owner_isTrue() {
        assertThat(accountAccess.isOwner(anaIban, as(anaId))).isTrue();
    }

    @Test
    void isOwner_anotherCustomer_isFalse() {
        assertThat(accountAccess.isOwner(anaIban, as(beaId))).isFalse();
    }

    @Test
    void isOwner_unknownIban_isFalse() {
        assertThat(accountAccess.isOwner(UNKNOWN_IBAN, as(anaId))).isFalse();
    }

    @Test
    void isOwner_ibanWithSpacesAndLowercase_isTrue() {
        String written = anaIban.toLowerCase(Locale.ROOT).replaceAll("(.{4})", "$1 ").trim();

        assertThat(accountAccess.isOwner(written, as(anaId))).isTrue();
    }

    // The admin's token has sub "admin": not a customer id, so never an owner
    @Test
    void isOwner_nameThatIsNotACustomerId_isFalse() {
        assertThat(accountAccess.isOwner(anaIban, new TestingAuthenticationToken("admin", null))).isFalse();
    }

    @Test
    void cardIsOwner_ownerOfTheAccount_isTrue() throws Exception {
        long cardId = issueCard();

        assertThat(cardAccess.isOwner(cardId, as(anaId))).isTrue();
    }

    @Test
    void cardIsOwner_anotherCustomerUnknownCardOrAdmin_isFalse() throws Exception {
        long cardId = issueCard();

        assertThat(cardAccess.isOwner(cardId, as(beaId))).isFalse();
        assertThat(cardAccess.isOwner(Long.MAX_VALUE, as(anaId))).isFalse();
        assertThat(cardAccess.isOwner(cardId, new TestingAuthenticationToken("admin", null))).isFalse();
    }

    @Test
    void getByIban_owner_returns200() throws Exception {
        mockMvc.perform(get("/api/accounts/{iban}", anaIban).with(asCustomer(anaId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.iban").value(anaIban));
    }

    @Test
    void getByIban_anotherCustomer_returns403Problem() throws Exception {
        mockMvc.perform(get("/api/accounts/{iban}", anaIban).with(asCustomer(beaId)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }

    // A 404 would tell Bea that the IBAN does not exist; only an admin learns that
    @Test
    void getByIban_unknownIban_customerGets403AndAdminGets404() throws Exception {
        mockMvc.perform(get("/api/accounts/{iban}", UNKNOWN_IBAN).with(asCustomer(beaId)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/accounts/{iban}", UNKNOWN_IBAN).with(asAdmin()))
                .andExpect(status().isNotFound());
    }

    @Test
    void getByIban_admin_returns200() throws Exception {
        mockMvc.perform(get("/api/accounts/{iban}", anaIban).with(asAdmin()))
                .andExpect(status().isOk());
    }

    @Test
    void close_owner_returns204() throws Exception {
        mockMvc.perform(delete("/api/accounts/{iban}", anaIban).with(asCustomer(anaId)))
                .andExpect(status().isNoContent());
    }

    @Test
    void close_anotherCustomer_returns403AndTheAccountStaysOpen() throws Exception {
        mockMvc.perform(delete("/api/accounts/{iban}", anaIban).with(asCustomer(beaId)))
                .andExpect(status().isForbidden());

        assertThat(accountRepository.findByIban(anaIban).orElseThrow().getStatus()).isEqualTo(AccountStatus.ACTIVE);
    }

    @Test
    void close_unknownIban_customerGets403AndAdminGets404() throws Exception {
        mockMvc.perform(delete("/api/accounts/{iban}", UNKNOWN_IBAN).with(asCustomer(beaId)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/accounts/{iban}", UNKNOWN_IBAN).with(asAdmin()))
                .andExpect(status().isNotFound());
    }

    @Test
    void close_admin_returns204() throws Exception {
        mockMvc.perform(delete("/api/accounts/{iban}", anaIban).with(asAdmin()))
                .andExpect(status().isNoContent());

        assertThat(accountRepository.findByIban(anaIban).orElseThrow().getStatus()).isEqualTo(AccountStatus.CLOSED);
    }

    @Test
    void issueCard_owner_returns201() throws Exception {
        mockMvc.perform(post("/api/accounts/{iban}/cards", anaIban).with(asCustomer(anaId)))
                .andExpect(status().isCreated());
    }

    @Test
    void issueCard_anotherCustomer_returns403AndSavesNothing() throws Exception {
        mockMvc.perform(post("/api/accounts/{iban}/cards", anaIban).with(asCustomer(beaId)))
                .andExpect(status().isForbidden());

        assertThat(cardRepository.count()).isZero();
    }

    @Test
    void listCards_owner_returns200() throws Exception {
        issueCard();

        mockMvc.perform(get("/api/accounts/{iban}/cards", anaIban).with(asCustomer(anaId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void listCards_anotherCustomer_returns403() throws Exception {
        issueCard();

        mockMvc.perform(get("/api/accounts/{iban}/cards", anaIban).with(asCustomer(beaId)))
                .andExpect(status().isForbidden());
    }

    @Test
    void listCards_unknownIban_customerGets403AndAdminGets404() throws Exception {
        mockMvc.perform(get("/api/accounts/{iban}/cards", UNKNOWN_IBAN).with(asCustomer(beaId)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/accounts/{iban}/cards", UNKNOWN_IBAN).with(asAdmin()))
                .andExpect(status().isNotFound());
    }

    @Test
    void listCards_admin_returns200() throws Exception {
        issueCard();

        mockMvc.perform(get("/api/accounts/{iban}/cards", anaIban).with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void getCard_owner_returns200() throws Exception {
        long cardId = issueCard();

        mockMvc.perform(get("/api/cards/{id}", cardId).with(asCustomer(anaId)))
                .andExpect(status().isOk());
    }

    @Test
    void getCard_anotherCustomer_returns403() throws Exception {
        long cardId = issueCard();

        mockMvc.perform(get("/api/cards/{id}", cardId).with(asCustomer(beaId)))
                .andExpect(status().isForbidden());
    }

    @Test
    void getCard_unknownId_customerGets403AndAdminGets404() throws Exception {
        mockMvc.perform(get("/api/cards/{id}", Long.MAX_VALUE).with(asCustomer(beaId)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/cards/{id}", Long.MAX_VALUE).with(asAdmin()))
                .andExpect(status().isNotFound());
    }

    @Test
    void changeCardStatus_owner_returns200() throws Exception {
        long cardId = issueCard();

        mockMvc.perform(blockCard(cardId).with(asCustomer(anaId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"));
    }

    @Test
    void changeCardStatus_anotherCustomer_returns403AndTheCardStaysActive() throws Exception {
        long cardId = issueCard();

        mockMvc.perform(blockCard(cardId).with(asCustomer(beaId)))
                .andExpect(status().isForbidden());

        assertThat(cardRepository.findById(cardId).orElseThrow().getStatus()).isEqualTo(CardStatus.ACTIVE);
    }

    @Test
    void changeCardStatus_unknownId_customerGets403AndAdminGets404() throws Exception {
        mockMvc.perform(blockCard(Long.MAX_VALUE).with(asCustomer(beaId)))
                .andExpect(status().isForbidden());
        mockMvc.perform(blockCard(Long.MAX_VALUE).with(asAdmin()))
                .andExpect(status().isNotFound());
    }

    private static MockHttpServletRequestBuilder blockCard(long cardId) {
        return put("/api/cards/{id}/status", cardId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"status": "BLOCKED"}
                        """);
    }

    private long issueCard() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/accounts/{iban}/cards", anaIban).with(asCustomer(anaId)))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    // The name of the authentication is the token's sub, the customer id
    private static Authentication as(long customerId) {
        return new TestingAuthenticationToken(String.valueOf(customerId), null);
    }

    // A passport number and email that no other test uses, so customers never collide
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
