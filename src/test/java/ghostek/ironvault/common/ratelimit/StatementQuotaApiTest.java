package ghostek.ironvault.common.ratelimit;

import ghostek.ironvault.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The daily quota on statement requests (#297), next to the per-minute limit in the same bucket. Its own class with
// its own limits: with the clock stopped no token comes back, and with 10 a minute against 3 a day the fourth
// request can only be refused by the day. RateLimitApiTest keeps the per-minute limit of 2 and shows it unchanged
@SpringBootTest(properties = {"app.rate-limit.statements-per-minute=10", "app.rate-limit.statements-per-day=3"})
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, RateLimitApiTest.StoppedClock.class})
class StatementQuotaApiTest {

    // An IBAN no test customer owns: asking for its statement is 403 after the limit has counted
    private static final String STATEMENTS = "/api/accounts/ES8099990001459999999999/statements";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void statement_fourthRequestInADay_returns429_whileAnotherCallerGetsThrough() throws Exception {
        statement(910001L).andExpect(status().isForbidden()).andExpect(header().string("X-Rate-Limit-Remaining", "2"));
        statement(910001L).andExpect(status().isForbidden());
        statement(910001L).andExpect(status().isForbidden()).andExpect(header().string("X-Rate-Limit-Remaining", "0"));

        statement(910001L)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", not("0")))
                .andExpect(header().string("X-Rate-Limit-Remaining", "0"))
                .andExpect(jsonPath("$.title").value("Too many requests"));
        statement(910002L).andExpect(status().isForbidden());
    }

    private ResultActions statement(long customerId) throws Exception {
        return mockMvc.perform(post(STATEMENTS)
                .param("month", "2026-01")
                .with(asCustomer(customerId))
                .with(fromIp("10.0.1.1")));
    }

    private static RequestPostProcessor fromIp(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }
}
