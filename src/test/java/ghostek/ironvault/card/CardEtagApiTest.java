package ghostek.ironvault.card;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// GET /api/cards/{id} with an ETag: 304 while the card has not changed (#263)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CardEtagApiTest {

    private static final MediaType JSON_PATCH = MediaType.valueOf("application/json-patch+json");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CardExpiryJob cardExpiryJob;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long ana;
    private long cardId;

    @BeforeEach
    void issueCard() throws Exception {
        ana = registerCustomer();
        MvcResult account = mockMvc.perform(post("/api/customers/{id}/accounts", ana)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\": \"CHECKING\", \"currency\": \"EUR\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        String iban = JsonPath.read(account.getResponse().getContentAsString(), "$.iban");
        MvcResult card = mockMvc.perform(post("/api/accounts/{iban}/cards", iban).with(asCustomer(ana)))
                .andExpect(status().isCreated())
                .andReturn();
        cardId = ((Number) JsonPath.read(card.getResponse().getContentAsString(), "$.id")).longValue();
    }

    // A browser may keep the card but must ask again before using it, and no shared cache keeps it
    @Test
    void read_owner_returnsTheCardWithAnETagAndPrivateNoCache() throws Exception {
        read(asCustomer(ana), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(cardId))
                .andExpect(header().exists("ETag"))
                .andExpect(header().string("Cache-Control", containsString("private")))
                .andExpect(header().string("Cache-Control", containsString("no-cache")))
                .andExpect(header().string("Cache-Control", not(containsString("no-store"))));
    }

    @Test
    void read_withTheCurrentETag_returns304WithoutBody() throws Exception {
        String etag = etag();

        read(asCustomer(ana), etag)
                .andExpect(status().isNotModified())
                .andExpect(header().string("ETag", etag))
                .andExpect(content().string(""));
    }

    // Every change moves the version, and so the ETag
    @Test
    void read_afterBlockingOrPatching_returns200WithAnotherETag() throws Exception {
        String first = etag();
        mockMvc.perform(put("/api/cards/{id}/status", cardId)
                        .with(asCustomer(ana))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"BLOCKED\"}"))
                .andExpect(status().isOk());

        String second = read(asCustomer(ana), first)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"))
                .andReturn().getResponse().getHeader("ETag");
        assertThat(second).isNotEqualTo(first);

        mockMvc.perform(patch("/api/cards/{id}", cardId)
                        .with(asCustomer(ana))
                        .contentType(JSON_PATCH)
                        .content("[{\"op\": \"replace\", \"path\": \"/dailyLimit\", \"value\": 50.00}]"))
                .andExpect(status().isNoContent());
        read(asCustomer(ana), second).andExpect(status().isOk());
        assertThat(etag()).isNotEqualTo(second);
    }

    @Test
    void read_afterTheExpiryJobCancelsTheCard_returnsAnotherETag() throws Exception {
        String before = etag();
        jdbcTemplate.update("update cards set expiry_date = ? where id = ?",
                LocalDate.now(ZoneOffset.UTC).minusDays(1), cardId);

        cardExpiryJob.cancelExpiredCards();

        read(asCustomer(ana), before)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(etag()).isNotEqualTo(before);
    }

    @Test
    void read_withAnotherETag_returns200WithTheBody() throws Exception {
        read(asCustomer(ana), "\"999\"")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(cardId));
    }

    // Security runs first: the right ETag never tells another customer the card has not changed
    @Test
    void read_anotherCustomerWithTheRightETag_returns403_noToken401() throws Exception {
        String etag = etag();

        read(asCustomer(registerCustomer()), etag).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/cards/{id}", cardId).header("If-None-Match", etag))
                .andExpect(status().isUnauthorized());
    }

    private String etag() throws Exception {
        return read(asCustomer(ana), null)
                .andExpect(status().isOk())
                .andReturn().getResponse().getHeader("ETag");
    }

    private ResultActions read(RequestPostProcessor caller, String ifNoneMatch) throws Exception {
        var request = get("/api/cards/{id}", cardId).with(caller);
        if (ifNoneMatch != null) {
            request.header("If-None-Match", ifNoneMatch);
        }
        return mockMvc.perform(request);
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
