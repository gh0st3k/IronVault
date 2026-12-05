package ghostek.ironvault.exchange;

import org.springframework.context.annotation.Configuration;
import org.springframework.resilience.annotation.EnableResilientMethods;

// @EnableResilientMethods turns on the proxies behind @Retryable and @ConcurrencyLimit, which are part of
// Spring Framework 7 itself (course page 29). Without it both annotations would be ignored
@Configuration
@EnableResilientMethods
public class ResilienceConfig {
}
