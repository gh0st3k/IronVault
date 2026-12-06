package ghostek.ironvault.statement;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.ConversionService;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

// @Async only works through the Spring proxy that @EnableAsync turns on, so this small context has both and
// checks that the job really runs on another thread. No database is needed
@SpringJUnitConfig({AsyncConfig.class, StatementGenerator.class, StatementGeneratorAsyncTest.Conversions.class})
@TestPropertySource(properties = "app.statements.delay=0s")
class StatementGeneratorAsyncTest {

    // Spring Boot is what turns "0s" into a Duration; a plain Spring context needs its conversion service
    @Configuration
    static class Conversions {
        @Bean
        static ConversionService conversionService() {
            return ApplicationConversionService.getSharedInstance();
        }
    }

    @MockitoBean
    private StatementCalculator calculator;

    @Autowired
    private StatementGenerator generator;

    @Test
    void generate_runsOnAnotherThread() throws Exception {
        AtomicReference<Thread> jobThread = new AtomicReference<>();
        doAnswer(invocation -> {
            jobThread.set(Thread.currentThread());
            return null;
        }).when(calculator).fill(anyLong());

        generator.generate(7L).get(5, TimeUnit.SECONDS);

        assertThat(jobThread.get()).isNotNull().isNotSameAs(Thread.currentThread());
    }
}
