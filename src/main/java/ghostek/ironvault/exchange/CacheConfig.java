package ghostek.ironvault.exchange;

import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Configuration;

// @EnableCaching turns on the proxies behind @Cacheable (course page 22). Spring Boot sees Caffeine on the
// classpath and builds a Caffeine cache manager with the spec from application.properties
@Configuration
@EnableCaching
public class CacheConfig {
}
