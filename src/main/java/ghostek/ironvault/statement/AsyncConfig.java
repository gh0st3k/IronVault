package ghostek.ironvault.statement;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

// @EnableAsync turns on the proxies behind @Async (course page 20). Without it generate would run on the
// request's own thread and the request would wait for the whole statement
@Configuration
@EnableAsync
public class AsyncConfig {
}
