package ghostek.ironvault.transaction;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.card.CardRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Deposits and withdrawals through the whole application against a real PostgreSQL: the balance, the ledger
// row and the database checks are the real ones. Customers and accounts are created through the API
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CashMovementApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private CardRepository cardRepository;

    // Other test classes delete customers and accounts: ledger rows point to accounts, so they go first
    @AfterEach
    void deleteMovementsAndAccounts() {
        transactionRepository.deleteAll();
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void deposit_owner_returns201WithLocationAndChangesTheBalance() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);

        MvcResult result = deposit(asCustomer(ana), iban, "100.50", "Salary")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("DEPOSIT"))
                .andExpect(jsonPath("$.amount").value(100.50))
                .andExpect(jsonPath("$.balanceAfter").value(100.50))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.description").value("Salary"))
                .andExpect(jsonPath("$.counterpartyIban").doesNotExist())
                .andExpect(jsonPath("$.createdAt").isNotEmpty())
                .andReturn();

        long id = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
        assertThat(result.getResponse().getHeader("Location")).endsWith("/api/transactions/" + id);
        assertThat(balanceOf(iban)).isEqualByComparingTo("100.50");
        assertThat(transactionRepository.count()).isEqualTo(1);
    }

    // The movement reads the same in the POST answer and in a later GET: two decimals, no blank description
    @Test
    void deposit_wholeAmountAndBlankDescription_storesTwoDecimalsAndNoDescription() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);

        String body = deposit(asCustomer(ana), iban, "5", "   ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.description").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).contains("\"amount\":5.00");
    }

    // Zero, negative and more than two decimals are refused before the service runs
    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1.001"})
    void deposit_invalidAmount_returns400AndWritesNothing(String amount) throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);

        deposit(asCustomer(ana), iban, amount, null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.amount").exists());

        assertThat(balanceOf(iban)).isEqualByComparingTo("0");
        assertThat(transactionRepository.count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"FROZEN", "CLOSED"})
    void deposit_accountNotActive_returns409AndWritesNothing(String status) throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        setStatus(iban, AccountStatus.valueOf(status));

        deposit(asCustomer(ana), iban, "10.00", null)
                .andExpect(status().isConflict())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));

        assertThat(transactionRepository.count()).isZero();
    }

    // Moving money is for the owner only (#55): neither another customer nor an admin may do it
    @Test
    void deposit_anotherCustomerOrAdmin_returns403AndChangesNothing() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String iban = openAccount(ana);

        deposit(asCustomer(bea), iban, "10.00", null).andExpect(status().isForbidden());
        deposit(asAdmin(), iban, "10.00", null).andExpect(status().isForbidden());

        assertThat(balanceOf(iban)).isEqualByComparingTo("0");
        assertThat(transactionRepository.count()).isZero();
    }

    @Test
    void withdraw_owner_returns201AndTakesTheMoney() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        deposit(asCustomer(ana), iban, "100.00", null).andExpect(status().isCreated());

        withdraw(asCustomer(ana), iban, "30.25", "Cash")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("WITHDRAWAL"))
                .andExpect(jsonPath("$.amount").value(30.25))
                .andExpect(jsonPath("$.balanceAfter").value(69.75));

        assertThat(balanceOf(iban)).isEqualByComparingTo("69.75");
        assertThat(transactionRepository.count()).isEqualTo(2);
    }

    // The whole balance can go: the account is left at zero, never below
    @Test
    void withdraw_wholeBalance_leavesZero() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        deposit(asCustomer(ana), iban, "50.00", null).andExpect(status().isCreated());

        withdraw(asCustomer(ana), iban, "50.00", null).andExpect(status().isCreated());

        assertThat(balanceOf(iban)).isEqualByComparingTo("0");
    }

    @Test
    void withdraw_moreThanTheBalance_returns422WithTheBalanceAndChangesNothing() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        deposit(asCustomer(ana), iban, "20.00", null).andExpect(status().isCreated());

        withdraw(asCustomer(ana), iban, "20.01", null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Insufficient funds"))
                .andExpect(jsonPath("$.balance").value(20.00));

        assertThat(balanceOf(iban)).isEqualByComparingTo("20.00");
        assertThat(transactionRepository.count()).isEqualTo(1);
    }

    @Test
    void withdraw_frozenAccount_returns409() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        deposit(asCustomer(ana), iban, "20.00", null).andExpect(status().isCreated());
        setStatus(iban, AccountStatus.FROZEN);

        withdraw(asCustomer(ana), iban, "5.00", null).andExpect(status().isConflict());

        assertThat(balanceOf(iban)).isEqualByComparingTo("20.00");
    }

    @Test
    void withdraw_anotherCustomerOrAdmin_returns403AndChangesNothing() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String iban = openAccount(ana);
        deposit(asCustomer(ana), iban, "20.00", null).andExpect(status().isCreated());

        withdraw(asCustomer(bea), iban, "5.00", null).andExpect(status().isForbidden());
        withdraw(asAdmin(), iban, "5.00", null).andExpect(status().isForbidden());

        assertThat(balanceOf(iban)).isEqualByComparingTo("20.00");
    }

    // Reading a movement is like reading its account: the owner or an admin
    // An Idempotency-Key makes a deposit safe to send again after a lost answer (#374): the same key answers the
    // movement already made, with its Location, and the money moves once
    @Test
    void deposit_replayedWithTheSameKey_returnsTheSameMovementAndMovesTheMoneyOnce() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        UUID key = UUID.randomUUID();
        String location = keyed(asCustomer(ana), iban, "deposits", "40.00", key)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader("Location");

        keyed(asCustomer(ana), iban, "deposits", "40.00", key)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", location))
                .andExpect(jsonPath("$.balanceAfter").value(40.00));

        assertThat(balanceOf(iban)).isEqualByComparingTo("40.00");
        assertThat(transactionRepository.count()).isEqualTo(1);
    }

    @Test
    void withdraw_replayedWithTheSameKey_takesTheMoneyOnce() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        deposit(asCustomer(ana), iban, "100.00", null).andExpect(status().isCreated());
        UUID key = UUID.randomUUID();
        keyed(asCustomer(ana), iban, "withdrawals", "30.00", key).andExpect(status().isCreated());

        keyed(asCustomer(ana), iban, "withdrawals", "30.00", key)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.balanceAfter").value(70.00));

        assertThat(balanceOf(iban)).isEqualByComparingTo("70.00");
        assertThat(transactionRepository.count()).isEqualTo(2);
    }

    // The same key for another movement is a client bug, as for transfers: refused, nothing moves
    @Test
    void deposit_sameKeyWithAnotherAmountOrAsAWithdrawal_returns422AndMovesNothingMore() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        UUID key = UUID.randomUUID();
        keyed(asCustomer(ana), iban, "deposits", "40.00", key).andExpect(status().isCreated());

        keyed(asCustomer(ana), iban, "deposits", "41.00", key)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.title").value("Idempotency key already used"));
        keyed(asCustomer(ana), iban, "withdrawals", "40.00", key)
                .andExpect(status().isUnprocessableContent());

        assertThat(balanceOf(iban)).isEqualByComparingTo("40.00");
        assertThat(transactionRepository.count()).isEqualTo(1);
    }

    @Test
    void getMovement_ownerOrAdmin_returns200() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        long id = idOf(deposit(asCustomer(ana), iban, "12.00", "Gift").andExpect(status().isCreated()).andReturn());

        mockMvc.perform(get("/api/transactions/{id}", id).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.type").value("DEPOSIT"))
                .andExpect(jsonPath("$.description").value("Gift"));
        mockMvc.perform(get("/api/transactions/{id}", id).with(asAdmin()))
                .andExpect(status().isOk());
    }

    // Another customer gets 403 even for an id that does not exist, so ids cannot be probed; only an admin
    // can see the 404
    @Test
    void getMovement_anotherCustomer_returns403_unknownAsAdmin_returns404() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String iban = openAccount(ana);
        long id = idOf(deposit(asCustomer(ana), iban, "12.00", null).andExpect(status().isCreated()).andReturn());

        mockMvc.perform(get("/api/transactions/{id}", id).with(asCustomer(bea)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/transactions/{id}", Long.MAX_VALUE).with(asCustomer(bea)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/transactions/{id}", Long.MAX_VALUE).with(asAdmin()))
                .andExpect(status().isNotFound());
    }

    private static long idOf(MvcResult result) throws Exception {
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private ResultActions withdraw(RequestPostProcessor who, String iban, String amount, String description)
            throws Exception {
        return move(who, iban, "withdrawals", amount, description);
    }

    private ResultActions deposit(RequestPostProcessor who, String iban, String amount, String description)
            throws Exception {
        return move(who, iban, "deposits", amount, description);
    }

    private ResultActions keyed(RequestPostProcessor who, String iban, String kind, String amount, UUID key)
            throws Exception {
        return mockMvc.perform(post("/api/accounts/{iban}/" + kind, iban)
                .with(who)
                .header("Idempotency-Key", key.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": %s}".formatted(amount)));
    }

    private ResultActions move(RequestPostProcessor who, String iban, String kind, String amount,
                               String description) throws Exception {
        String body = description == null
                ? "{\"amount\": %s}".formatted(amount)
                : "{\"amount\": %s, \"description\": \"%s\"}".formatted(amount, description);
        return mockMvc.perform(post("/api/accounts/{iban}/" + kind, iban)
                .with(who)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private BigDecimal balanceOf(String iban) {
        return accountRepository.findByIban(iban).map(Account::getBalance).orElseThrow();
    }

    // Frozen has no endpoint yet, and closing needs the API flow: setting the status directly is enough here
    private void setStatus(String iban, AccountStatus status) {
        Account account = accountRepository.findByIban(iban).orElseThrow();
        account.setStatus(status);
        accountRepository.save(account);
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
