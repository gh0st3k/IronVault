package ghostek.ironvault.transaction;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// A balance that would not fit NUMERIC(19,2) is refused with 409 before anything is written, instead of the
// 500 PostgreSQL's refusal used to become
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class BalanceOverflowApiTest {

    private static final String LARGEST = "99999999999999999.99";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private AccountRepository accountRepository;

    @AfterEach
    void deleteAll() {
        transactionRepository.deleteAll();
        transferRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void deposit_intoAFullAccount_returns409AndChangesNothing() throws Exception {
        long ana = registerCustomer();
        String full = openAccount(ana);
        deposit(ana, full, LARGEST).andExpect(status().isCreated());

        deposit(ana, full, "0.01")
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Account " + full + " cannot hold that much money"));

        assertThat(balanceOf(full)).isEqualByComparingTo(LARGEST);
        assertThat(transactionRepository.count()).isEqualTo(1);
    }

    @Test
    void transfer_intoAFullAccount_returns409AndTheSourceKeepsItsMoney() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String full = openAccount(ana);
        String from = openAccount(bea);
        deposit(ana, full, LARGEST).andExpect(status().isCreated());
        deposit(bea, from, "10.00").andExpect(status().isCreated());

        mockMvc.perform(post("/api/transfers")
                        .with(asCustomer(bea))
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromIban\": \"%s\", \"toIban\": \"%s\", \"amount\": 0.01}".formatted(from, full)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Account " + full + " cannot hold that much money"));

        assertThat(balanceOf(from)).isEqualByComparingTo("10.00");
        assertThat(balanceOf(full)).isEqualByComparingTo(LARGEST);
        assertThat(transferRepository.count()).isZero();
    }

    private BigDecimal balanceOf(String iban) {
        return accountRepository.findByIban(iban).orElseThrow().getBalance();
    }

    private ResultActions deposit(long customerId, String iban, String amount) throws Exception {
        return mockMvc.perform(post("/api/accounts/{iban}/deposits", iban)
                .with(asCustomer(customerId))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\": %s}".formatted(amount)));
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
