package ghostek.ironvault.audit.dto;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.audit.AuditEntry;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

// One audit line as the admin sees it
@Schema(description = "One completed transfer in the audit log")
public record AuditEntryResponse(
        @Schema(description = "Id of the line", example = "1")
        Long id,
        @Schema(description = "Id of the transfer", example = "42")
        Long transferId,
        @Schema(description = "Account the money left", example = "ES8099990001450000000001")
        String fromIban,
        @Schema(description = "Account the money went to", example = "ES7921000813610123456789")
        String toIban,
        @Schema(description = "Amount, two decimals", example = "25.50")
        BigDecimal amount,
        @Schema(description = "Currency of the amount", example = "EUR")
        AccountCurrency currency,
        @Schema(description = "When the transfer committed, in UTC", example = "2026-12-07T09:30:00Z")
        OffsetDateTime completedAt,
        @Schema(description = "When this line was written, in UTC", example = "2026-12-07T09:30:00.120Z")
        OffsetDateTime recordedAt) {

    public static AuditEntryResponse from(AuditEntry entry) {
        return new AuditEntryResponse(entry.getId(), entry.getTransferId(), entry.getFromIban(), entry.getToIban(),
                entry.getAmount(), entry.getCurrency(), entry.getCompletedAt(), entry.getRecordedAt());
    }
}
