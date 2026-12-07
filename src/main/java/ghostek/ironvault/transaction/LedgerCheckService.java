package ghostek.ironvault.transaction;

import ghostek.ironvault.transaction.dto.LedgerCheckResponse;
import ghostek.ironvault.transaction.dto.LedgerMismatch;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

// Every change of a balance writes a movement in the same transaction, and the movement keeps the balance it left.
// So the balance of an account must equal the balanceAfter of its newest movement: this checks it, as a bank
// reconciles its books every night. It only reports; a mismatch is for a person to look at
@Service
@RequiredArgsConstructor
public class LedgerCheckService {

    private final TransactionRepository transactionRepository;

    // For LedgerCheckJob only. No @PreAuthorize: the job runs on the scheduler's thread with no logged-in user,
    // and no controller calls it
    @Transactional(readOnly = true)
    public LedgerCheckResponse check() {
        return runCheck();
    }

    // The same check on demand, for the controller: administrators only
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN')")
    public LedgerCheckResponse checkAsAdmin() {
        return runCheck();
    }

    private LedgerCheckResponse runCheck() {
        List<LedgerMismatch> mismatches = transactionRepository.findNewestThatDoNotMatchTheirAccount().stream()
                .map(LedgerMismatch::from)
                .toList();
        return new LedgerCheckResponse(OffsetDateTime.now(ZoneOffset.UTC), mismatches.isEmpty(), mismatches);
    }
}
