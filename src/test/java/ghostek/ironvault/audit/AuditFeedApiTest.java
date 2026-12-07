package ghostek.ironvault.audit;

import com.jayway.jsonpath.JsonPath;
import ghostek.ironvault.TestcontainersConfiguration;
import ghostek.ironvault.account.AccountCurrency;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// GET /api/audit-log/feed: the audit log read with a cursor (#253). The lines are saved here directly
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuditFeedApiTest {

    private static final String FROM = "ES8099990001450000000001";
    private static final String TO = "ES8099990001450000000002";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuditEntryRepository auditEntryRepository;

    private long nextTransferId = 2_000_000;

    // Other classes make transfers whose audit lines arrive a moment later: start and end with an empty log
    @BeforeEach
    @AfterEach
    void emptyTheLog() {
        auditEntryRepository.deleteAll();
    }

    // Five lines, two per page: 5 4, then 3 2, then 1 and no cursor
    @Test
    void feed_fiveLinesTwoAtATime_walksBackToTheOldest() throws Exception {
        List<Long> ids = saveLines(5);

        String first = feed(null, 2)
                .andExpect(jsonPath("$.data[*].id").value(contains(id(ids, 4), id(ids, 3))))
                .andExpect(jsonPath("$.nextCursor").value(ids.get(3)))
                .andReturn().getResponse().getContentAsString();
        String second = feed(cursorOf(first), 2)
                .andExpect(jsonPath("$.data[*].id").value(contains(id(ids, 2), id(ids, 1))))
                .andExpect(jsonPath("$.nextCursor").value(ids.get(1)))
                .andReturn().getResponse().getContentAsString();
        feed(cursorOf(second), 2)
                .andExpect(jsonPath("$.data[*].id").value(contains(id(ids, 0))))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    // What the cursor is for: a new line at the top does not shift the next page
    @Test
    void feed_aLineSavedBetweenTwoPages_doesNotChangeTheSecond() throws Exception {
        List<Long> ids = saveLines(5);
        String first = feed(null, 2).andReturn().getResponse().getContentAsString();

        saveLines(1);

        feed(cursorOf(first), 2)
                .andExpect(jsonPath("$.data[*].id").value(contains(id(ids, 2), id(ids, 1))));
    }

    @Test
    void feed_withoutLimit_returnsTwentyAtMost() throws Exception {
        saveLines(21);

        mockMvc.perform(get("/api/audit-log/feed").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(20))
                .andExpect(jsonPath("$.nextCursor").isNumber());
    }

    @Test
    void feed_emptyLog_returnsNoLinesAndNoCursor() throws Exception {
        mockMvc.perform(get("/api/audit-log/feed").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    @Test
    void feed_limitOutOfRange_returns400() throws Exception {
        for (String limit : new String[]{"0", "101"}) {
            mockMvc.perform(get("/api/audit-log/feed").param("limit", limit).with(asAdmin()))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void feed_asCustomerOrWithoutToken_returns403Or401() throws Exception {
        mockMvc.perform(get("/api/audit-log/feed").with(asCustomer(1L)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/audit-log/feed"))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions feed(Long cursor, int limit) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/audit-log/feed").param("limit", String.valueOf(limit)).with(asAdmin());
        if (cursor != null) {
            request = request.param("cursor", String.valueOf(cursor));
        }
        return mockMvc.perform(request).andExpect(status().isOk());
    }

    private static Long cursorOf(String body) {
        return ((Number) JsonPath.read(body, "$.nextCursor")).longValue();
    }

    private static int id(List<Long> ids, int index) {
        return ids.get(index).intValue();
    }

    // Saved one by one, so the ids grow in this order
    private List<Long> saveLines(int count) {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            AuditEntry entry = new AuditEntry();
            entry.setTransferId(nextTransferId++);
            entry.setFromIban(FROM);
            entry.setToIban(TO);
            entry.setAmount(new BigDecimal("10.00"));
            entry.setCurrency(AccountCurrency.EUR);
            entry.setCompletedAt(OffsetDateTime.now(ZoneOffset.UTC));
            ids.add(auditEntryRepository.save(entry).getId());
        }
        return ids;
    }
}
