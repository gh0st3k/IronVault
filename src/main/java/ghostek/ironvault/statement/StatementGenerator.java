package ghostek.ironvault.statement;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;

// The background job that builds a statement. Its own bean on purpose: @Async works through a Spring proxy,
// so it only applies when another bean calls generate (course page 20: no self-invocation)
@Slf4j
@Component
public class StatementGenerator {

    private final StatementCalculator calculator;
    private final Duration delay;

    // @Value reads app.statements.delay, 2 s when it is not set; the tests set it to 0
    public StatementGenerator(StatementCalculator calculator,
                              @Value("${app.statements.delay:2s}") Duration delay) {
        this.calculator = calculator;
        this.delay = delay;
    }

    // @Async: the caller gets the CompletableFuture at once and this runs on a thread of Spring Boot's task
    // pool, so the request answers 202 without waiting. Any error marks the statement FAILED instead of
    // leaving it PENDING for ever
    @Async
    public CompletableFuture<Void> generate(Long statementId) {
        try {
            // Stands in for a slow job, such as building a PDF
            Thread.sleep(delay);
            calculator.fill(statementId);
        } catch (InterruptedException e) {
            // Keep the interrupt for whoever asked this thread to stop
            Thread.currentThread().interrupt();
            calculator.markFailed(statementId);
        } catch (RuntimeException e) {
            log.warn("Statement {} failed", statementId, e);
            calculator.markFailed(statementId);
        }
        return CompletableFuture.completedFuture(null);
    }
}
