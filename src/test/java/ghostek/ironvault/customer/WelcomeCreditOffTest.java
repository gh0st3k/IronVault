package ghostek.ironvault.customer;

import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.transaction.TransactionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The amount at 0 turns the credit off, and the test configuration sets 0, so this runs with the same settings as
// the rest of the suite and reuses its application context: registration works and the customer has no account
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WelcomeCreditOffTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @AfterEach
    void cleanDatabase() {
        transactionRepository.deleteAll();
        accountRepository.deleteAll();
        customerRepository.deleteAll();
    }

    @Test
    void register_withTheAmountAtZero_createsTheCustomerWithoutAnAccount() throws Exception {
        mockMvc.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON).content("""
                        {
                          "documentType": "DNI",
                          "documentCountry": "ES",
                          "documentNumber": "12345678Z",
                          "password": "CorrectHorse42!",
                          "confirmPassword": "CorrectHorse42!",
                          "firstName": "Ana",
                          "firstSurname": "Silva",
                          "email": "ana@example.com",
                          "phone": "600123123",
                          "address": "Rua Augusta 10, Lisboa",
                          "birthDate": "1990-05-17"
                        }
                        """))
                .andExpect(status().isCreated());

        assertThat(customerRepository.count()).isEqualTo(1);
        assertThat(accountRepository.count()).isZero();
        assertThat(transactionRepository.count()).isZero();
    }
}
