package ghostek.ironvault.statement;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.concurrent.TimeUnit;

// A periodic cleanup (course page 20): the job of a statement waits in memory, so if the application stops before
// it runs, the statement would stay PENDING for ever and the client would poll it without end
@Slf4j
@Component
public class StatementCleanupJob {

    private final StatementCalculator statementCalculator;
    private final Duration stuckAfter;

    // @Value reads app.statements.stuck-after, 5 minutes when it is not set: far more than the two seconds a job
    // takes, so only a statement whose job is gone gets there
    public StatementCleanupJob(StatementCalculator statementCalculator,
                               @Value("${app.statements.stuck-after:5m}") Duration stuckAfter) {
        this.statementCalculator = statementCalculator;
        this.stuckAfter = stuckAfter;
    }

    // fixedDelay and not fixedRate: the next run starts a minute after the last one ended, so two runs never
    // overlap even if one is slow
    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
    public void failStuck() {
        OffsetDateTime before = OffsetDateTime.now(ZoneOffset.UTC).minus(stuckAfter);
        int failed = statementCalculator.failPendingCreatedBefore(before);
        if (failed > 0) {
            log.info("Marked {} statements FAILED after {} pending", failed, stuckAfter);
        }
    }
}
