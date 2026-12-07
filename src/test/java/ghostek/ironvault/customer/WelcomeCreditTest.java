package ghostek.ironvault.customer;

import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.account.AccountType;
import ghostek.ironvault.card.CardRepository;
import ghostek.ironvault.customer.dto.CustomerRequest;
import ghostek.ironvault.transaction.Transaction;
import ghostek.ironvault.transaction.TransactionRepository;
import ghostek.ironvault.transaction.TransactionType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Limit;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// The credit itself, without HTTP: the amount is set here, since the rest of the suite runs with 0. Same
// annotations and properties as WelcomeCreditApiTest, so both reuse one application context: every extra context
// keeps its own pool of database connections open until the end of the run
@SpringBootTest(properties = "app.welcome-credit.amount=1000.00")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WelcomeCreditTest {

    @Autowired
    private WelcomeCredit welcomeCredit;

    @Autowired
    private CustomerService customerService;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private CardRepository cardRepository;

    @AfterEach
    void cleanDatabase() {
        transactionRepository.deleteAll();
        cardRepository.deleteAll();
        accountRepository.deleteAll();
        customerRepository.deleteAll();
    }

    @Test
    void grant_newCustomer_opensAnEuroCheckingAccountWithTheAmountAsADeposit() {
        Long customerId = customerService.registerCustomer(request()).id();

        welcomeCredit.grant(customerId);

        List<Account> accounts = accountRepository.findByCustomerIdOrderByIdAsc(customerId);
        assertThat(accounts).hasSize(1);
        Account account = accounts.getFirst();
        assertThat(account.getType()).isEqualTo(AccountType.CHECKING);
        assertThat(account.getCurrency()).isEqualTo(AccountCurrency.EUR);
        assertThat(account.getBalance()).isEqualByComparingTo("1000.00");
        List<Transaction> history = transactionRepository.findByAccountIdOrderByIdDesc(account.getId(), Limit.of(10));
        assertThat(history).hasSize(1);
        assertThat(history.getFirst().getType()).isEqualTo(TransactionType.DEPOSIT);
        assertThat(history.getFirst().getAmount()).isEqualByComparingTo("1000.00");
        assertThat(history.getFirst().getDescription()).isEqualTo("Welcome credit");
    }

    // The credit runs as the customer, and nobody stays logged in on the thread afterwards
    @Test
    void grant_leavesNoOneLoggedIn() {
        Long customerId = customerService.registerCustomer(request()).id();

        welcomeCredit.grant(customerId);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    // An unknown customer cannot be given an account: the credit fails instead of creating one
    @Test
    void grant_unknownCustomer_opensNothing() {
        assertThatThrownBy(() -> welcomeCredit.grant(999_999_999L)).isInstanceOf(RuntimeException.class);

        assertThat(accountRepository.count()).isZero();
    }

    private static CustomerRequest request() {
        return new CustomerRequest(DocumentType.DNI, "ES", "12345678Z", "Secret123!", "Secret123!",
                "Ana", "Garcia", null, "welcome@example.com", "600123123", "Rua do Vilar 1",
                LocalDate.of(1990, 1, 1));
    }
}
