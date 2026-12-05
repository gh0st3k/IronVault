package ghostek.ironvault.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// @EnableScheduling (page 20) turns on @Scheduled methods, such as the heartbeat of the notification
// streams. Once for the whole application
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
