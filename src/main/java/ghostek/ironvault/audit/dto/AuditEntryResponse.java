package ghostek.ironvault.audit.dto;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.audit.AuditEntry;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

// One audit line as the admin sees it
public record AuditEntryResponse(
        Long id,
        Long transferId,
        String fromIban,
        String toIban,
        BigDecimal amount,
        AccountCurrency currency,
        OffsetDateTime completedAt,
        OffsetDateTime recordedAt) {

    public static AuditEntryResponse from(AuditEntry entry) {
        return new AuditEntryResponse(entry.getId(), entry.getTransferId(), entry.getFromIban(), entry.getToIban(),
                entry.getAmount(), entry.getCurrency(), entry.getCompletedAt(), entry.getRecordedAt());
    }
}
