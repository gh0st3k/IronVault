package ghostek.ironvault.transaction;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountRepository;
import ghostek.ironvault.account.Iban;
import ghostek.ironvault.card.CardRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The history of an account in its two shapes from course page 13: numbered pages with Query by Example
// filters (page 12), and a cursor feed for infinite scrolling
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class HistoryApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TransferRepository transferRepository;

    @Autowired
    private CardRepository cardRepository;

    @AfterEach
    void deleteMoney() {
        transactionRepository.deleteAll();
        transferRepository.deleteAll();
        cardRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void history_25Movements_pageOf10_newestFirstWithTotals() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        for (int i = 1; i <= 25; i++) {
            move(ana, iban, "deposits", i + ".00", "Deposit " + i);
        }

        mockMvc.perform(get("/api/accounts/{iban}/transactions", iban).param("size", "10").with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(10))
                .andExpect(jsonPath("$.content[0].description").value("Deposit 25"))
                .andExpect(jsonPath("$.page.totalElements").value(25))
                .andExpect(jsonPath("$.page.totalPages").value(3));
    }

    @Test
    void history_typeFilter_returnsOnlyThatType() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        move(ana, iban, "deposits", "50.00", null);
        move(ana, iban, "withdrawals", "10.00", null);
        move(ana, iban, "withdrawals", "5.00", null);

        mockMvc.perform(get("/api/accounts/{iban}/transactions", iban).param("type", "WITHDRAWAL")
                        .with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[*].type").value(org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.is("WITHDRAWAL"))));
    }

    // Query by Example with a matcher: description contains the text, whatever the case
    @Test
    void history_descriptionFilter_containsIgnoringCase() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        move(ana, iban, "deposits", "500.00", "Salary");
        move(ana, iban, "withdrawals", "300.00", "Rent March");
        move(ana, iban, "withdrawals", "100.00", "rent april");

        mockMvc.perform(get("/api/accounts/{iban}/transactions", iban).param("description", "RENT")
                        .with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.page.totalElements").value(2));
    }

    // The probe holds only the account's id, and that is enough to keep other accounts' movements out
    @Test
    void history_neverShowsAnotherAccountsMovements() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String anaIban = openAccount(ana);
        String beaIban = openAccount(bea);
        move(ana, anaIban, "deposits", "10.00", "Rent share");
        move(bea, beaIban, "deposits", "20.00", "Rent share");
        move(bea, beaIban, "deposits", "30.00", "Rent share");

        mockMvc.perform(get("/api/accounts/{iban}/transactions", anaIban).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(1));
        mockMvc.perform(get("/api/accounts/{iban}/transactions", anaIban).param("description", "rent")
                        .with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    // LIKE wildcards typed by the client are searched as text, not as patterns
    @Test
    void history_descriptionWithAWildcard_isSearchedLiterally() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        move(ana, iban, "deposits", "10.00", "Salary");
        move(ana, iban, "deposits", "10.00", "Refund 100%");

        mockMvc.perform(get("/api/accounts/{iban}/transactions", iban).param("description", "%")
                        .with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(1));
        mockMvc.perform(get("/api/accounts/{iban}/transactions", iban).param("description", "_")
                        .with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(0));
    }

    // Sorting by a field the movements do not have is the client's mistake: 400, not 500
    @Test
    void history_sortByAnUnknownField_returns400() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);

        mockMvc.perform(get("/api/accounts/{iban}/transactions", iban).param("sort", "nope")
                        .with(asCustomer(ana)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid sort"));
    }

    @Test
    void history_emptyAccount_returns200WithAnEmptyPageAndFeed() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);

        mockMvc.perform(get("/api/accounts/{iban}/transactions", iban).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mockMvc.perform(get("/api/accounts/{iban}/transactions/feed", iban).with(asCustomer(ana)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0))
                .andExpect(jsonPath("$.nextCursor").isEmpty());
    }

    // Walking the feed with the cursor gives every movement exactly once, newest first, and ends with null
    @Test
    void feed_walkWithTheCursor_returnsAll25OnceInOrderAndEndsWithNull() throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);
        for (int i = 1; i <= 25; i++) {
            move(ana, iban, "deposits", "1.00", null);
        }

        List<Long> seen = new ArrayList<>();
        Long cursor = null;
        int calls = 0;
        do {
            var request = get("/api/accounts/{iban}/transactions/feed", iban).param("limit", "10")
                    .with(asCustomer(ana));
            if (cursor != null) {
                request = request.param("cursor", cursor.toString());
            }
            String body = mockMvc.perform(request).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            List<Number> ids = JsonPath.read(body, "$.data[*].id");
            ids.forEach(id -> seen.add(id.longValue()));
            Number next = JsonPath.read(body, "$.nextCursor");
            cursor = next == null ? null : next.longValue();
            calls++;
        } while (cursor != null && calls < 10);

        assertThat(calls).isEqualTo(3);
        assertThat(seen).hasSize(25).doesNotHaveDuplicates();
        assertThat(seen).isSortedAccordingTo((a, b) -> Long.compare(b, a));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "101"})
    void feed_limitOutOfRange_returns400(String limit) throws Exception {
        long ana = registerCustomer();
        String iban = openAccount(ana);

        mockMvc.perform(get("/api/accounts/{iban}/transactions/feed", iban).param("limit", limit)
                        .with(asCustomer(ana)))
                .andExpect(status().isBadRequest());
    }

    // Reading the history follows the account's read rule: owner or admin; another customer gets 403
    @Test
    void history_anotherCustomer_returns403_unknownAccountAsAdmin_returns404() throws Exception {
        long ana = registerCustomer();
        long bea = registerCustomer();
        String iban = openAccount(ana);
        String unknown = Iban.generate(9_999_999_999L);

        mockMvc.perform(get("/api/accounts/{iban}/transactions", iban).with(asCustomer(bea)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/accounts/{iban}/transactions/feed", iban).with(asCustomer(bea)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/accounts/{iban}/transactions", iban).with(asAdmin()))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/accounts/{iban}/transactions", unknown).with(asAdmin()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/accounts/{iban}/transactions/feed", unknown).with(asAdmin()))
                .andExpect(status().isNotFound());
    }

    private void move(long customerId, String iban, String kind, String amount, String description)
            throws Exception {
        String body = description == null
                ? "{\"amount\": %s}".formatted(amount)
                : "{\"amount\": %s, \"description\": \"%s\"}".formatted(amount, description);
        mockMvc.perform(post("/api/accounts/{iban}/" + kind, iban)
                        .with(asCustomer(customerId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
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
