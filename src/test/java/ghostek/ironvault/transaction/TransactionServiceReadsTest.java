package ghostek.ironvault.transaction;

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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The two reads other modules use (the statement job). They are called with no logged-in user, as the job does:
// they have no @PreAuthorize. The movements are inserted with SQL to fix their created_at
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TransactionServiceReadsTest {

    private static final OffsetDateTime MOMENT = OffsetDateTime.of(2026, 11, 1, 0, 0, 0, 0, ZoneOffset.UTC);

    private static final String INSERT = """
            INSERT INTO transactions (account_id, type, amount, balance_after, currency, created_at)
            VALUES (?, 'DEPOSIT', ?, ?, 'EUR', ?)
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private AccountRepository accountRepository;

    private Long accountId;

    @BeforeEach
    void openAccount() throws Exception {
        long customerId = registerCustomer();
        MvcResult result = mockMvc.perform(post("/api/customers/{customerId}/accounts", customerId)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"CHECKING\", \"currency\": \"EUR\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String iban = JsonPath.read(result.getResponse().getContentAsString(), "$.iban");
        accountId = accountRepository.findByIban(iban).orElseThrow().getId();
    }

    @AfterEach
    void deleteMovementsAndAccounts() {
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void balanceBefore_takesTheLastMovementBeforeTheMoment() {
        insert("100.00", "100.00", MOMENT.minusDays(2));
        insert("50.00", "150.00", MOMENT.minusDays(1));
        insert("30.00", "180.00", MOMENT.plusDays(1));

        assertThat(transactionService.balanceBefore(accountId, MOMENT)).isEqualByComparingTo("150.00");
    }

    @Test
    void balanceBefore_withoutMovementsBefore_isZero() {
        insert("30.00", "30.00", MOMENT.plusDays(1));

        assertThat(transactionService.balanceBefore(accountId, MOMENT)).isEqualByComparingTo("0");
    }

    @Test
    void movementsBetween_returnsOnlyTheOnesInsideOldestFirst() {
        insert("100.00", "100.00", MOMENT.minusDays(1));
        insert("10.00", "110.00", MOMENT.plusDays(1));
        insert("20.00", "130.00", MOMENT.plusDays(2));
        insert("40.00", "170.00", MOMENT.plusDays(40));

        List<Transaction> movements =
                transactionService.movementsBetween(accountId, MOMENT, MOMENT.plusMonths(1));

        assertThat(movements).extracting(Transaction::getAmount)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(new BigDecimal("10.00"), new BigDecimal("20.00"));
    }

    @Test
    void movementsBetween_withoutMovementsInside_isEmpty() {
        insert("100.00", "100.00", MOMENT.minusDays(1));

        assertThat(transactionService.movementsBetween(accountId, MOMENT, MOMENT.plusMonths(1))).isEmpty();
    }

    private void insert(String amount, String balanceAfter, OffsetDateTime createdAt) {
        jdbcTemplate.update(INSERT, accountId, new BigDecimal(amount), new BigDecimal(balanceAfter), createdAt);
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
