package ghostek.ironvault.standingorder;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.transaction.TransactionRepository;
import ghostek.ironvault.transaction.TransferRepository;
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

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Closing an account cancels the standing orders it pays from, through the AccountClosed event (#163)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StandingOrderAccountClosedTest {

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

    private LocalDate today;
    private long ana;
    private String from;
    private long bob;
    private String to;

    // Orders are created on today's day so the job would pay them today. No order can have a day above 28
    @BeforeEach
    void openAccounts() throws Exception {
        today = LocalDate.now(ZoneOffset.UTC);
        assumeTrue(today.getDayOfMonth() <= 28, "no order can have a day above 28");
        ana = registerCustomer();
        from = openAccount(ana);
        bob = registerCustomer();
        to = openAccount(bob);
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
    void closeAccount_cancelsItsActiveOrders_andKeepsAnEarlierCancellation() throws Exception {
        long first = createOrder(ana, from, to);
        long second = createOrder(ana, from, to);
        long cancelledBefore = createOrder(ana, from, to);
        mockMvc.perform(delete("/api/standing-orders/{id}", cancelledBefore).with(asCustomer(ana)))
                .andExpect(status().isNoContent());
        OffsetDateTime earlierCancellation = cancelledAt(cancelledBefore);

        closeAccount(ana, from);

        mockMvc.perform(get("/api/accounts/{iban}/standing-orders", from).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
        assertThat(cancelledAt(first)).isNotNull();
        assertThat(cancelledAt(second)).isNotNull();
        assertThat(cancelledAt(cancelledBefore)).isEqualTo(earlierCancellation);
    }

    @Test
    void closeAccount_orderOfAnotherAccountOfTheSameCustomer_staysActive() throws Exception {
        String other = openAccount(ana);
        long otherOrder = createOrder(ana, other, to);

        closeAccount(ana, from);

        assertThat(cancelledAt(otherOrder)).isNull();
    }

    // The destination may be any IBAN: an order paying into the closed account is not ours to cancel
    @Test
    void closeAccount_orderPayingIntoIt_staysActive() throws Exception {
        long intoClosed = createOrder(bob, to, from);

        closeAccount(ana, from);

        assertThat(cancelledAt(intoClosed)).isNull();
    }

    @Test
    void payDueOrders_afterTheAccountIsClosed_paysNothingAndKeepsTheLastStatus() throws Exception {
        long id = createOrder(ana, from, to);
        closeAccount(ana, from);

        standingOrderJob.payDueOrders();

        assertThat(transferRepository.findAll()).isEmpty();
        StandingOrder order = standingOrderRepository.findById(id).orElseThrow();
        assertThat(order.getLastStatus()).isNull();
        assertThat(order.getNextRunOn()).isEqualTo(today);
    }

    private OffsetDateTime cancelledAt(long orderId) {
        return standingOrderRepository.findById(orderId).orElseThrow().getCancelledAt();
    }

    // A new account has balance zero, so its owner can close it
    private void closeAccount(long customerId, String iban) throws Exception {
        mockMvc.perform(delete("/api/accounts/{iban}", iban).with(asCustomer(customerId)))
                .andExpect(status().isNoContent());
    }

    private long createOrder(long customerId, String fromIban, String toIban) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/accounts/{iban}/standing-orders", fromIban)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"toIban": "%s", "amount": 30.00, "description": "Rent", "dayOfMonth": %d}
                                """.formatted(toIban, today.getDayOfMonth())))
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
