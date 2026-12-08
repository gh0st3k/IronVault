package ghostek.ironvault.common.ratelimit;

import io.github.bucket4j.TimeMeter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// The clock the token buckets read to refill. In the application it is the system clock, the default of
// Bucket4j. A bean of its own so the tests of the limits can stop time: on a slow machine a token could come
// back in the middle of a test (one every 12 s at five a minute) and let through a request that should be 429
@Configuration
public class RateLimitClock {

    @Bean
    TimeMeter rateLimitTimeMeter() {
        return TimeMeter.SYSTEM_MILLISECONDS;
    }
}
