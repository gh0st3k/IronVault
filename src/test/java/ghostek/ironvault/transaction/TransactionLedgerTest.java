package ghostek.ironvault.transaction;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.account.AccountRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The ledger against a real PostgreSQL: the account is opened through the API, so the movement points to a
// real row and the checks of the migration run for real
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TransactionLedgerTest {

    private static final String INSERT = """
            INSERT INTO transactions (account_id, type, amount, balance_after, currency, created_at)
            VALUES (?, 'DEPOSIT', ?, ?, 'EUR', now())
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    private Long accountId;

    @BeforeEach
    void openAccount() throws Exception {
        long customerId = registerCustomer();
        MvcResult result = mockMvc.perform(post("/api/customers/{customerId}/accounts", customerId)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type": "CHECKING", "currency": "EUR"}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String iban = JsonPath.read(result.getResponse().getContentAsString(), "$.iban");
        accountId = accountRepository.findByIban(iban).orElseThrow().getId();
    }

    // Movements point to accounts, and the other tests delete accounts and customers: the movements go first
    @AfterEach
    void deleteMovementsAndAccounts() {
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
    }

    // The test has no transaction, so save commits and findById reads a fresh row: the scale of 2 comes from
    // NUMERIC(19,2), not from the object we saved
    @Test
    void save_movement_isReadBackWithItsAccountAndScaleTwo() {
        Account account = accountRepository.findById(accountId).orElseThrow();
        Transaction movement = new Transaction();
        movement.setAccount(account);
        movement.setType(TransactionType.DEPOSIT);
        movement.setAmount(new BigDecimal("25.5"));
        movement.setBalanceAfter(new BigDecimal("25.5"));
        movement.setCurrency(AccountCurrency.EUR);
        movement.setDescription("First deposit");
        Long id = transactionRepository.save(movement).getId();

        Transaction stored = transactionRepository.findById(id).orElseThrow();

        assertThat(stored.getAmount()).isEqualTo(new BigDecimal("25.50"));
        assertThat(stored.getBalanceAfter()).isEqualTo(new BigDecimal("25.50"));
        assertThat(stored.getType()).isEqualTo(TransactionType.DEPOSIT);
        assertThat(stored.getCurrency()).isEqualTo(AccountCurrency.EUR);
        // getId() of a LAZY proxy does not query the database: Hibernate already knows the foreign key
        assertThat(stored.getAccount().getId()).isEqualTo(accountId);
        assertThat(stored.getCreatedAt()).isNotNull();
    }

    @Test
    void insert_positiveAmount_isStored() {
        jdbcTemplate.update(INSERT, accountId, new BigDecimal("10.50"), new BigDecimal("10.50"));

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM transactions", Long.class)).isEqualTo(1);
    }

    @Test
    void insert_zeroAmount_isRejectedByTheDatabase() {
        assertThatThrownBy(() -> jdbcTemplate.update(INSERT, accountId, BigDecimal.ZERO, BigDecimal.ZERO))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void insert_negativeAmount_isRejectedByTheDatabase() {
        assertThatThrownBy(() -> jdbcTemplate.update(INSERT, accountId, new BigDecimal("-5.00"), BigDecimal.ZERO))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void isDebit_movementsThatTakeMoneyOut_areDebits() {
        assertThat(TransactionType.WITHDRAWAL.isDebit()).isTrue();
        assertThat(TransactionType.TRANSFER_OUT.isDebit()).isTrue();
        assertThat(TransactionType.CARD_PAYMENT.isDebit()).isTrue();
        assertThat(TransactionType.AUTOMATED_PAYMENT.isDebit()).isTrue();
    }

    @Test
    void isDebit_movementsThatBringMoneyIn_areNotDebits() {
        assertThat(TransactionType.DEPOSIT.isDebit()).isFalse();
        assertThat(TransactionType.TRANSFER_IN.isDebit()).isFalse();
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
