package ghostek.ironvault.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

// Retry-After must never be shorter than the real wait: a client that obeys it has to find a token
class RetryAfterSecondsTest {

    @Test
    void roundsAPartialSecondUp() {
        assertThat(RateLimitFilter.retryAfterSeconds(TimeUnit.MILLISECONDS.toNanos(11_500))).isEqualTo(12);
        assertThat(RateLimitFilter.retryAfterSeconds(TimeUnit.MILLISECONDS.toNanos(200))).isEqualTo(1);
    }

    @Test
    void keepsAWholeNumberOfSeconds() {
        assertThat(RateLimitFilter.retryAfterSeconds(TimeUnit.SECONDS.toNanos(12))).isEqualTo(12);
    }

    @Test
    void isAtLeastOneSecond() {
        assertThat(RateLimitFilter.retryAfterSeconds(0)).isEqualTo(1);
    }
}
