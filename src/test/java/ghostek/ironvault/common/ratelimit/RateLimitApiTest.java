package ghostek.ironvault.common.ratelimit;

import ghostek.ironvault.TestcontainersConfiguration;
import io.github.bucket4j.TimeMeter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.net.URI;

import static ghostek.ironvault.common.security.TestTokens.asAdmin;
import static ghostek.ironvault.common.security.TestTokens.asCustomer;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The real limits through the whole application. The rest of the test suite runs with high limits
// (src/test/resources/config/application.properties); this class sets the ones of the spec. Each test uses its
// own client IPs and callers, so the buckets of one test never affect another
@SpringBootTest(properties = {"app.rate-limit.login-per-minute=5", "app.rate-limit.transfers-per-minute=2",
        "app.rate-limit.registrations-per-minute=3", "app.rate-limit.statements-per-minute=2"})
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, RateLimitApiTest.StoppedClock.class})
class RateLimitApiTest {

    // The buckets read this clock instead of the system's, and it never moves: no token comes back during a test,
    // however slow the machine is, so "the sixth attempt is 429" holds every time. Retry-After is still worked
    // out from the refill rate, so it stays above 0
    @TestConfiguration
    static class StoppedClock {
        @Bean
        @Primary
        TimeMeter stoppedTimeMeter() {
            return new TimeMeter() {
                @Override
                public long currentTimeNanos() {
                    return 0;
                }

                @Override
                public boolean isWallClockBased() {
                    return false;
                }
            };
        }
    }

    // An IBAN no test customer owns: asking for its statement is 403 after the limit has counted
    private static final String NOT_THEIR_IBAN = "ES8099990001459999999999";
    private static final String STATEMENTS = "/api/accounts/" + NOT_THEIR_IBAN + "/statements";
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

    // A path can be written with percent-encoding ("%6C" is "l", "%74" is "t"). Spring decodes it and still
    // reaches the login and the transfers, so the limit has to count it as the same route
    @Test
    void login_withAPercentEncodedPath_isLimitedLikeThePlainOne() throws Exception {
        for (int i = 0; i < 5; i++) {
            encodedLogin("10.0.0.5").andExpect(status().isUnauthorized());
        }

        encodedLogin("10.0.0.5").andExpect(status().isTooManyRequests());
        login("10.0.0.5").andExpect(status().isTooManyRequests());
    }

    @Test
    void transfer_withAPercentEncodedPath_isLimitedLikeThePlainOne() throws Exception {
        encodedTransfer(900003L).andExpect(status().isBadRequest());
        encodedTransfer(900003L).andExpect(status().isBadRequest());

        encodedTransfer(900003L).andExpect(status().isTooManyRequests());
    }

    // Each registration costs an Argon2id hash, so it is limited per address like the login. The limit counts
    // before any check, so an empty body (400) is enough
    @Test
    void register_fourthAttemptWithALimitOfThree_returns429_whileAnotherIpGetsThrough() throws Exception {
        for (int i = 0; i < 3; i++) {
            register("10.0.0.7").andExpect(status().isBadRequest());
        }

        register("10.0.0.7")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", not("0")))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Too many requests"))
                .andExpect(jsonPath("$.instance").value("/api/customers"));
        register("10.0.0.8").andExpect(status().isBadRequest());
    }

    // "%63" is "c"
    @Test
    void register_withAPercentEncodedPath_isLimitedLikeThePlainOne() throws Exception {
        for (int i = 0; i < 3; i++) {
            encodedRegister("10.0.0.9").andExpect(status().isBadRequest());
        }

        encodedRegister("10.0.0.9").andExpect(status().isTooManyRequests());
        register("10.0.0.9").andExpect(status().isTooManyRequests());
    }

    // Only POST creates a customer: listing them is not limited
    @Test
    void listCustomers_manyRequests_isNeverLimited() throws Exception {
        for (int i = 0; i < 8; i++) {
            mockMvc.perform(get("/api/customers").with(asAdmin()).with(fromIp("10.0.0.10")))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void otherRoutes_manyRequests_areNeverLimited() throws Exception {
        for (int i = 0; i < 8; i++) {
            mockMvc.perform(post("/api/auth/refresh").with(fromIp("10.0.0.3")))
                    .andExpect(status().isUnauthorized());
        }
    }

    // Each statement request starts a job on another thread. The limit counts attempts before any check, so a
    // request for an account that is not the caller's (403) is enough. Keyed by the caller, like the transfers
    @Test
    void statement_thirdRequestWithALimitOfTwo_returns429_whileAnotherCallerGetsThrough() throws Exception {
        statement(900011L).andExpect(status().isForbidden());
        statement(900011L).andExpect(status().isForbidden());

        statement(900011L)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", not("0")))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Too many requests"))
                .andExpect(jsonPath("$.instance").value(STATEMENTS));
        statement(900012L).andExpect(status().isForbidden());
    }

    // "%73" is "s"
    @Test
    void statement_withAPercentEncodedPath_isLimitedLikeThePlainOne() throws Exception {
        encodedStatement(900013L).andExpect(status().isForbidden());
        encodedStatement(900013L).andExpect(status().isForbidden());

        encodedStatement(900013L).andExpect(status().isTooManyRequests());
        statement(900013L).andExpect(status().isTooManyRequests());
    }

    // One bucket per route: using up the statements leaves the transfers alone, and the other way round
    @Test
    void statementsAndTransfers_haveSeparateBuckets() throws Exception {
        statement(900014L).andExpect(status().isForbidden());
        statement(900014L).andExpect(status().isForbidden());
        statement(900014L).andExpect(status().isTooManyRequests());
        transfer(900014L).andExpect(status().isBadRequest());

        transfer(900015L).andExpect(status().isBadRequest());
        transfer(900015L).andExpect(status().isBadRequest());
        transfer(900015L).andExpect(status().isTooManyRequests());
        statement(900015L).andExpect(status().isForbidden());
    }

    // Only POST starts a job: the list, reading one and deleting one are not limited
    @Test
    void listStatements_manyRequests_isNeverLimited() throws Exception {
        for (int i = 0; i < 8; i++) {
            mockMvc.perform(get(STATEMENTS).with(asCustomer(900016L)).with(fromIp("10.0.0.11")))
                    .andExpect(status().isForbidden());
        }
    }

    // The client is told how many requests it has left after this one, and 0 next to Retry-After once refused
    @Test
    void login_carriesTheRemainingAttempts_downToZeroOnThe429() throws Exception {
        login("10.0.0.20").andExpect(header().string("X-Rate-Limit-Remaining", "4"));
        for (int i = 0; i < 3; i++) {
            login("10.0.0.20").andExpect(status().isUnauthorized());
        }
        login("10.0.0.20").andExpect(header().string("X-Rate-Limit-Remaining", "0"));

        login("10.0.0.20")
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("X-Rate-Limit-Remaining", "0"))
                .andExpect(header().exists("Retry-After"));
    }

    // Each route counts in its own bucket, so a transfer does not lower what is left for statements
    @Test
    void transferAndStatement_carryTheRemainingCountOfTheirOwnBucket() throws Exception {
        transfer(900020L).andExpect(header().string("X-Rate-Limit-Remaining", "1"));
        statement(900020L).andExpect(header().string("X-Rate-Limit-Remaining", "1"));
        transfer(900020L).andExpect(header().string("X-Rate-Limit-Remaining", "0"));
        statement(900020L).andExpect(header().string("X-Rate-Limit-Remaining", "0"));
    }

    @Test
    void unlimitedRoute_hasNoRemainingHeader() throws Exception {
        mockMvc.perform(get("/api/customers").with(asAdmin()))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-Rate-Limit-Remaining"));
    }

    private ResultActions statement(long customerId) throws Exception {
        return mockMvc.perform(post(STATEMENTS)
                .param("month", "2026-01")
                .with(asCustomer(customerId))
                .with(fromIp("10.0.0.12")));
    }

    private ResultActions encodedStatement(long customerId) throws Exception {
        return mockMvc.perform(post(URI.create("/api/accounts/" + NOT_THEIR_IBAN + "/%73tatements?month=2026-01"))
                .with(asCustomer(customerId))
                .with(fromIp("10.0.0.13")));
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

    private ResultActions register(String ip) throws Exception {
        return mockMvc.perform(post("/api/customers")
                .with(fromIp(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"));
    }

    private ResultActions encodedRegister(String ip) throws Exception {
        return mockMvc.perform(post(URI.create("/api/%63ustomers"))
                .with(fromIp(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"));
    }

    // URI.create keeps the path as written; a String would have its "%" encoded again
    private ResultActions encodedLogin(String ip) throws Exception {
        return mockMvc.perform(post(URI.create("/api/auth/%6Cogin"))
                .with(fromIp(ip))
                .contentType(MediaType.APPLICATION_JSON)
                .content(WRONG_LOGIN));
    }

    private ResultActions encodedTransfer(long customerId) throws Exception {
        return mockMvc.perform(post(URI.create("/api/%74ransfers"))
                .with(asCustomer(customerId))
                .with(fromIp("10.0.0.6"))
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
