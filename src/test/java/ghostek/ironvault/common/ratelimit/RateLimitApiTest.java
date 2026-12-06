package ghostek.ironvault.common.ratelimit;

import ghostek.ironvault.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The real limits through the whole application. The rest of the test suite runs with high limits
// (src/test/resources/config/application.properties); this class sets the ones of the spec. Each test uses its
// own client IPs and callers, so the buckets of one test never affect another
@SpringBootTest(properties = {"app.rate-limit.login-per-minute=5", "app.rate-limit.transfers-per-minute=2"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RateLimitApiTest {

    private static final String WRONG_LOGIN = "{\"email\": \"nobody@example.com\", \"password\": \"Wrong-password-1\"}";

    @Autowired
    private MockMvc mockMvc;

    // Every attempt counts, right or wrong: the limit is there to slow down password guessing
    @Test
    void login_sixthAttemptInAMinute_returns429WithRetryAfter_whileAnotherIpGetsThrough() throws Exception {
        for (int i = 0; i < 5; i++) {
            login("10.0.0.1").andExpect(status().isUnauthorized());
        }

        login("10.0.0.1")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", not("0")))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.title").value("Too many requests"))
                .andExpect(jsonPath("$.instance").value("/api/auth/login"));
        login("10.0.0.2").andExpect(status().isUnauthorized());
    }

    // The limit counts attempts before any check, so a body without its Idempotency-Key (400) is enough here.
    // Transfers are keyed by the caller, so the same IP with another token still gets through
    @Test
    void transfer_thirdAttemptWithALimitOfTwo_returns429_whileAnotherCallerGetsThrough() throws Exception {
        transfer(900001L).andExpect(status().isBadRequest());
        transfer(900001L).andExpect(status().isBadRequest());

        transfer(900001L)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Too many requests"))
                .andExpect(jsonPath("$.instance").value("/api/transfers"));
        transfer(900002L).andExpect(status().isBadRequest());
    }

    @Test
    void otherRoutes_manyRequests_areNeverLimited() throws Exception {
        for (int i = 0; i < 8; i++) {
            mockMvc.perform(post("/api/auth/refresh").with(fromIp("10.0.0.3")))
                    .andExpect(status().isUnauthorized());
        }
    }

    private ResultActions login(String ip) throws Exception {
        return mockMvc.perform(post("/api/auth/login")
                .with(fromIp(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content(WRONG_LOGIN));
    }

    private ResultActions transfer(long customerId) throws Exception {
        return mockMvc.perform(post("/api/transfers")
                .with(asCustomer(customerId))
                .with(fromIp("10.0.0.4"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"));
    }

    private static RequestPostProcessor fromIp(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }
}
