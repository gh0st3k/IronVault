package ghostek.ironvault.statement;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// The bank removes the statements that failed a week ago (course page 20): they hold no figures, and the client can
// ask for the month again at any time. The fourth nightly job, after the ledger check and the card expiry
@Slf4j
@Component
@RequiredArgsConstructor
public class StatementPurgeJob {

    private final StatementService statementService;

    // @Scheduled with a cron from the properties: every night at 04:00. The tests turn it off with "-" and call
    // this method themselves
    @Scheduled(cron = "${app.statement-purge.cron}")
    public void purgeFailed() {
        long removed = statementService.purgeFailed();
        log.info("Statement purge: {} failed statement(s) removed", removed);
    }
}
