package ghostek.ironvault.card;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.account.AccountStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Closing an account and issuing a card on it at the same moment, many times. Whatever order the database picks,
// a closed account must never end with an ACTIVE card, and neither request may answer 500
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CardIssueWhileClosingTest {

    private static final int ROUNDS = 20;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CardRepository cardRepository;

    @Autowired
    private AccountRepository accountRepository;

    @AfterEach
    void deleteAll() {
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void closeAndIssueAtTheSameTime_closedAccountNeverKeepsAnActiveCard() throws Exception {
        long ana = registerCustomer();
        List<String> broken = new ArrayList<>();

        for (int round = 0; round < ROUNDS; round++) {
            String iban = openAccount(ana);
            CountDownLatch start = new CountDownLatch(1);
            int closeStatus;
            int issueStatus;
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                Future<Integer> close = pool.submit(() -> {
                    start.await();
                    return mockMvc.perform(delete("/api/accounts/{iban}", iban).with(asCustomer(ana)))
                            .andReturn().getResponse().getStatus();
                });
                Future<Integer> issue = pool.submit(() -> {
                    start.await();
                    return mockMvc.perform(post("/api/accounts/{iban}/cards", iban).with(asCustomer(ana)))
                            .andReturn().getResponse().getStatus();
                });
                start.countDown();
                closeStatus = close.get();
                issueStatus = issue.get();
            }

            assertThat(closeStatus).as("close in round %d", round).isEqualTo(204);
            assertThat(issueStatus).as("issue in round %d", round).isIn(201, 409);
            Account account = accountRepository.findByIban(iban).orElseThrow();
            boolean activeCard = cardRepository.findByAccountIdOrderByIdAsc(account.getId()).stream()
                    .anyMatch(card -> card.getStatus() == CardStatus.ACTIVE);
            if (account.getStatus() == AccountStatus.CLOSED && activeCard) {
                broken.add("round " + round);
            }
        }

        assertThat(broken).as("closed accounts left with an active card").isEmpty();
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
