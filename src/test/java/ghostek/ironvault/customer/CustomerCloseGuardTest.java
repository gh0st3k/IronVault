package ghostek.ironvault.customer;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.card.CardRepository;
import ghostek.ironvault.transaction.TransactionRepository;
import ghostek.ironvault.transaction.TransferRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// A customer can only be closed once every account of theirs is closed (#58), and closing never races past
// an account being opened at the same moment
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CustomerCloseGuardTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private CardRepository cardRepository;

    // Other test classes delete every customer, which the accounts left here would block
    @AfterEach
    void deleteAccounts() {
        transactionRepository.deleteAll();
        transferRepository.deleteAll();
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void close_withAnOpenAccount_returns409AndTheCustomerStaysOpen() throws Exception {
        long ana = saveCustomer();
        openAccount(ana);

        mockMvc.perform(delete("/api/customers/{id}", ana).with(asCustomer(ana)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Customer " + ana + " still has open accounts"));
        mockMvc.perform(delete("/api/customers/{id}", ana).with(asAdmin()))
                .andExpect(status().isConflict());

        assertThat(customerRepository.findById(ana).orElseThrow().isClosed()).isFalse();
    }

    // A frozen account is not closed: its money is still in the bank
    @Test
    void close_withAFrozenAccount_returns409() throws Exception {
        long ana = saveCustomer();
        String iban = openAccount(ana);
        var account = accountRepository.findByIban(iban).orElseThrow();
        account.setStatus(AccountStatus.FROZEN);
        accountRepository.save(account);

        mockMvc.perform(delete("/api/customers/{id}", ana).with(asCustomer(ana)))
                .andExpect(status().isConflict());
    }

    @Test
    void close_onceEveryAccountIsClosed_returns204() throws Exception {
        long ana = saveCustomer();
        String first = openAccount(ana);
        String second = openAccount(ana);
        mockMvc.perform(delete("/api/accounts/{iban}", first).with(asCustomer(ana))).andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/accounts/{iban}", second).with(asCustomer(ana))).andExpect(status().isNoContent());

        mockMvc.perform(delete("/api/customers/{id}", ana).with(asCustomer(ana)))
                .andExpect(status().isNoContent());

        assertThat(customerRepository.findById(ana).orElseThrow().isClosed()).isTrue();
    }

    // Closing and opening an account at the same moment, many times: whichever commits first wins, and the
    // other one is refused. Never a closed customer with an account that is not closed
    @Test
    void closeAndOpenAtTheSameTime_neverLeaveAClosedCustomerWithAnOpenAccount() throws Exception {
        for (int round = 0; round < 15; round++) {
            long customer = saveCustomer();
            CountDownLatch start = new CountDownLatch(1);
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                Future<Integer> close = pool.submit(() -> {
                    start.await();
                    return mockMvc.perform(delete("/api/customers/{id}", customer).with(asCustomer(customer)))
                            .andReturn().getResponse().getStatus();
                });
                Future<Integer> open = pool.submit(() -> {
                    start.await();
                    return mockMvc.perform(post("/api/customers/{id}/accounts", customer)
                                    .with(asCustomer(customer))
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"type\": \"CHECKING\", \"currency\": \"EUR\"}"))
                            .andReturn().getResponse().getStatus();
                });
                start.countDown();
                assertThat(close.get()).isIn(204, 409);
                assertThat(open.get()).isIn(201, 409);
            }

            boolean closed = customerRepository.findById(customer).orElseThrow().isClosed();
            boolean hasOpenAccount = accountRepository.findByCustomerIdOrderByIdAsc(customer).stream()
                    .anyMatch(account -> account.getStatus() != AccountStatus.CLOSED);
            assertThat(closed && hasOpenAccount).as("round %d: closed with an open account", round).isFalse();
        }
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

    // Saved straight through the repository: these tests are about closing, not registering
    private long saveCustomer() {
        String unique = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
        Customer customer = new Customer();
        customer.setDocumentType(DocumentType.PASSPORT);
        customer.setDocumentCountry("PT");
        customer.setDocumentNumber(unique);
        customer.setPasswordHash("not-a-real-hash");
        customer.setFirstName("Ana");
        customer.setFirstSurname("Silva");
        customer.setEmail(unique.toLowerCase(Locale.ROOT) + "@example.com");
        customer.setPhone("600000000");
        customer.setAddress("Rua Augusta 10");
        customer.setBirthDate(LocalDate.of(1990, 5, 17));
        return customerRepository.save(customer).getId();
    }
}
