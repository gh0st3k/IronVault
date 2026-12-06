package ghostek.ironvault.audit;

import ghostek.ironvault.transaction.TransferCompleted;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// Writes one audit line for every transfer that really happened (course page 24)
@Component
@RequiredArgsConstructor
public class AuditListener {

    private final AuditEntryRepository auditEntryRepository;

    // AFTER_COMMIT: the method runs only once the transfer committed; a transfer that rolled back never
    // reaches it. @Async: it runs on another thread, so the transfer's response does not wait for it.
    // The transfer's transaction has already ended, so the insert opens its own with REQUIRES_NEW.
    // @EnableAsync is already on statement.AsyncConfig; one is enough for the whole application
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onTransferCompleted(TransferCompleted event) {
        AuditEntry entry = new AuditEntry();
        entry.setTransferId(event.transferId());
        entry.setFromIban(event.fromIban());
        entry.setToIban(event.toIban());
        entry.setAmount(event.amount());
        entry.setCurrency(event.currency());
        entry.setCompletedAt(event.completedAt());
        auditEntryRepository.save(entry);
    }
}
