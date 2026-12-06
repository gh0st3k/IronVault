package ghostek.ironvault.standingorder;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.transaction.TransactionRepository;
import ghostek.ironvault.transaction.Transfer;
import ghostek.ironvault.transaction.TransferRepository;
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
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The monthly job, called directly: the cron is off in the test properties, so it only runs here when asked
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StandingOrderJobTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StandingOrderJob standingOrderJob;

    @Autowired
    private StandingOrderRepository standingOrderRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private LocalDate today;
    private long ana;
    private String from;
    private String to;

    // An order created on today's day of the month is due today. No order can have a day above 28
    @BeforeEach
    void openAccounts() throws Exception {
        today = LocalDate.now(ZoneOffset.UTC);
        assumeTrue(today.getDayOfMonth() <= 28, "no order can have a day above 28");
        ana = registerCustomer();
        from = openAccount(ana);
        to = openAccount(registerCustomer());
    }

    // Orders and ledger rows point to accounts and transfers: they go first
    @AfterEach
    void deleteAll() {
        standingOrderRepository.deleteAll();
        transactionRepository.deleteAll();
        transferRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void payDueOrders_orderDueToday_paysOnceAndMovesToNextMonth() throws Exception {
        deposit("100.00");
        long id = createOrder("30.00", today.getDayOfMonth());

        standingOrderJob.payDueOrders();

        assertThat(transfersFrom(from)).singleElement()
                .satisfies(transfer -> assertThat(transfer.getAmount()).isEqualByComparingTo("30.00"));
        assertThat(balanceOf(from)).isEqualByComparingTo("70.00");
        assertThat(balanceOf(to)).isEqualByComparingTo("30.00");
        StandingOrder order = standingOrderRepository.findById(id).orElseThrow();
        assertThat(order.getLastStatus()).isEqualTo(RunStatus.PAID);
        assertThat(order.getLastRunOn()).isEqualTo(today);
        assertThat(order.getNextRunOn()).isEqualTo(today.plusMonths(1));
    }

    @Test
    void payDueOrders_runAgainTheSameDay_makesNoSecondTransfer() throws Exception {
        deposit("100.00");
        createOrder("30.00", today.getDayOfMonth());

        standingOrderJob.payDueOrders();
        standingOrderJob.payDueOrders();

        assertThat(transfersFrom(from)).hasSize(1);
        assertThat(balanceOf(from)).isEqualByComparingTo("70.00");
    }

    // The same date again replays the same transfer: even if the order were due again for that date, the key
    // made of its id and date is the same, so nothing is paid twice
    @Test
    void payDueOrders_sameDateDueAgain_replaysInsteadOfPayingTwice() throws Exception {
        deposit("100.00");
        long id = createOrder("30.00", today.getDayOfMonth());
        standingOrderJob.payDueOrders();

        jdbcTemplate.update("update standing_orders set next_run_on = ? where id = ?", today, id);
        standingOrderJob.payDueOrders();

        assertThat(transfersFrom(from)).hasSize(1);
        assertThat(balanceOf(from)).isEqualByComparingTo("70.00");
    }

    @Test
    void payDueOrders_withoutFunds_failsWithoutTransferAndMovesOn() throws Exception {
        long id = createOrder("30.00", today.getDayOfMonth());

        standingOrderJob.payDueOrders();

        assertThat(transfersFrom(from)).isEmpty();
        assertThat(balanceOf(from)).isEqualByComparingTo("0.00");
        StandingOrder order = standingOrderRepository.findById(id).orElseThrow();
        assertThat(order.getLastStatus()).isEqualTo(RunStatus.FAILED);
        assertThat(order.getLastRunOn()).isEqualTo(today);
        assertThat(order.getNextRunOn()).isEqualTo(today.plusMonths(1));
    }

    // One order failing does not stop the next one
    @Test
    void payDueOrders_oneFails_theOtherIsStillPaid() throws Exception {
        deposit("50.00");
        long tooBig = createOrder("80.00", today.getDayOfMonth());
        long fits = createOrder("30.00", today.getDayOfMonth());

        standingOrderJob.payDueOrders();

        assertThat(standingOrderRepository.findById(tooBig).orElseThrow().getLastStatus()).isEqualTo(RunStatus.FAILED);
        assertThat(standingOrderRepository.findById(fits).orElseThrow().getLastStatus()).isEqualTo(RunStatus.PAID);
        assertThat(balanceOf(from)).isEqualByComparingTo("20.00");
    }

    @Test
    void payDueOrders_cancelledOrder_isNeverPaid() throws Exception {
        deposit("100.00");
        long id = createOrder("30.00", today.getDayOfMonth());
        mockMvc.perform(delete("/api/standing-orders/{id}", id).with(asCustomer(ana)))
                .andExpect(status().isNoContent());

        standingOrderJob.payDueOrders();

        assertThat(transfersFrom(from)).isEmpty();
        StandingOrder order = standingOrderRepository.findById(id).orElseThrow();
        assertThat(order.getLastStatus()).isNull();
        assertThat(order.getNextRunOn()).isEqualTo(today);
    }

    @Test
    void payDueOrders_orderInTheFuture_isLeftAlone() throws Exception {
        deposit("100.00");
        long id = createOrder("30.00", today.getDayOfMonth());
        jdbcTemplate.update("update standing_orders set next_run_on = ? where id = ?", today.plusDays(1), id);

        standingOrderJob.payDueOrders();

        assertThat(transfersFrom(from)).isEmpty();
        StandingOrder order = standingOrderRepository.findById(id).orElseThrow();
        assertThat(order.getLastStatus()).isNull();
        assertThat(order.getNextRunOn()).isEqualTo(today.plusDays(1));
    }

    private List<Transfer> transfersFrom(String iban) {
        long accountId = accountRepository.findByIban(iban).orElseThrow().getId();
        return transferRepository.findAll().stream()
                .filter(transfer -> transfer.getFromAccount().getId().equals(accountId))
                .toList();
    }

    private BigDecimal balanceOf(String iban) {
        return accountRepository.findByIban(iban).orElseThrow().getBalance();
    }

    private long createOrder(String amount, int dayOfMonth) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/accounts/{iban}/standing-orders", from)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toIban": "%s", "amount": %s, "description": "Rent", "dayOfMonth": %d}
                                """.formatted(to, amount, dayOfMonth)))
                .andExpect(status().isCreated())
                .andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    private void deposit(String amount) throws Exception {
        mockMvc.perform(post("/api/accounts/{iban}/deposits", from)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": %s}".formatted(amount)))
                .andExpect(status().isCreated());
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
