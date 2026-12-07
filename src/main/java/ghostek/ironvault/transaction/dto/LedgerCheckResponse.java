package ghostek.ironvault.transaction.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;
import java.util.List;

@Schema(description = "The result of comparing every balance with its ledger")
public record LedgerCheckResponse(
        @Schema(description = "When the check ran, in UTC", example = "2026-12-08T03:00:00Z")
        OffsetDateTime checkedAt,

        @Schema(description = "True when every balance matches its ledger", example = "true")
        boolean consistent,

        @Schema(description = "The accounts that do not match; empty when the books add up")
        List<LedgerMismatch> mismatches
) {
}
