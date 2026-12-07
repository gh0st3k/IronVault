package ghostek.ironvault.standingorder;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.transaction.TransactionRepository;
import ghostek.ironvault.transaction.Transfer;
import ghostek.ironvault.transaction.TransferRepository;
import ghostek.ironvault.transaction.TransferService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The job against a transfer that loses the race for the account's @Version. @MockitoSpyBean wraps the real
// TransferService: every call runs for real unless a test says to throw first, and the calls can be counted
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StandingOrderRetryTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StandingOrderJob standingOrderJob;

    @MockitoSpyBean
    private TransferService transferService;

    @Autowired
    private StandingOrderRepository standingOrderRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private AccountRepository accountRepository;

    private LocalDate today;
    private long ana;
    private String from;
    private String to;

    @BeforeEach
    void openAccounts() throws Exception {
        today = LocalDate.now(ZoneOffset.UTC);
        assumeTrue(today.getDayOfMonth() <= 28, "no order can have a day above 28");
        ana = registerCustomer();
        from = openAccount(ana);
        to = openAccount(registerCustomer());
    }

    @AfterEach
    void deleteAll() {
        standingOrderRepository.deleteAll();
        transactionRepository.deleteAll();
        transferRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void payDueOrders_lostTheRaceOnce_isRetriedAndPaidOnce() throws Exception {
        deposit("100.00");
        long id = createOrder("30.00", today.getDayOfMonth());
        doThrow(lostRace()).doCallRealMethod().when(spy()).transfer(any(), any());

        standingOrderJob.payDueOrders();

        verify(spy(), times(2)).transfer(any(), any());
        assertThat(standingOrderRepository.findById(id).orElseThrow().getLastStatus()).isEqualTo(RunStatus.PAID);
        assertThat(transfersFrom(from)).hasSize(1);
        assertThat(balanceOf(from)).isEqualByComparingTo("70.00");
        assertThat(balanceOf(to)).isEqualByComparingTo("30.00");
    }

    @Test
    void payDueOrders_lostTheRaceEveryTime_failsAfterThreeCalls() throws Exception {
        deposit("100.00");
        long id = createOrder("30.00", today.getDayOfMonth());
        doThrow(lostRace()).when(spy()).transfer(any(), any());

        standingOrderJob.payDueOrders();

        verify(spy(), times(3)).transfer(any(), any());
        assertThat(standingOrderRepository.findById(id).orElseThrow().getLastStatus()).isEqualTo(RunStatus.FAILED);
        assertThat(transfersFrom(from)).isEmpty();
        assertThat(balanceOf(from)).isEqualByComparingTo("100.00");
    }

    // Insufficient funds fails the same way every time, so it is never retried
    @Test
    void payDueOrders_withoutFunds_isCalledOnceAndFails() throws Exception {
        long id = createOrder("30.00", today.getDayOfMonth());

        standingOrderJob.payDueOrders();

        verify(spy(), times(1)).transfer(any(), any());
        assertThat(standingOrderRepository.findById(id).orElseThrow().getLastStatus()).isEqualTo(RunStatus.FAILED);
        assertThat(transfersFrom(from)).isEmpty();
    }

    // TransferService sits behind the proxy of @PreAuthorize, and the spy is the object behind it. Stubbing
    // through the proxy would run the access check with no caller, so the stubs and checks go to the spy itself
    private TransferService spy() {
        return AopTestUtils.getUltimateTargetObject(transferService);
    }

    private static ObjectOptimisticLockingFailureException lostRace() {
        return new ObjectOptimisticLockingFailureException("Account", 1L);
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
