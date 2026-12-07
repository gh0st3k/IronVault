package ghostek.ironvault.transaction;

import ghostek.ironvault.transaction.dto.LedgerCheckResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// The nightly reconciliation (course page 20): it changes nothing, it says in the log whether the books add up
@Slf4j
@Component
@RequiredArgsConstructor
public class LedgerCheckJob {

    private final LedgerCheckService ledgerCheckService;

    // @Scheduled with a cron from the properties: every night at 03:00. The tests turn it off with "-" and call
    // this method themselves
    @Scheduled(cron = "${app.ledger-check.cron}")
    public void checkLedger() {
        LedgerCheckResponse result = ledgerCheckService.check();
        if (result.consistent()) {
            log.info("Ledger check: every balance matches its ledger");
            return;
        }
        result.mismatches().forEach(mismatch -> log.error(
                "Ledger mismatch: account {} has balance {} but its newest movement {} left {}",
                mismatch.iban(), mismatch.balance(), mismatch.lastTransactionId(), mismatch.ledgerBalance()));
    }
}
