package ghostek.ironvault.statement.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import ghostek.ironvault.statement.Statement;
import ghostek.ironvault.statement.StatementStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;

// The figures and readyAt have no value while the statement is PENDING (or FAILED). @JsonInclude(NON_NULL)
// (course page 19) leaves those keys out of the JSON instead of sending them as null; a READY statement has all
// of them, and 0.00 is a value, so it stays. month is written as "2026-12"
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "A monthly statement. The figures are left out until it is READY")
public record StatementResponse(
        @Schema(description = "Id of the statement", example = "1")
        Long id,
        @Schema(description = "IBAN of the account", example = "ES8099990001450000000001")
        String iban,
        @Schema(description = "Month it covers, in UTC", example = "2026-11")
        YearMonth month,
        @Schema(description = "PENDING while it is built, then READY or FAILED", example = "READY")
        StatementStatus status,
        @Schema(description = "Balance before the first day of the month", example = "100.00")
        BigDecimal openingBalance,
        @Schema(description = "Balance after the last movement of the month", example = "250.00")
        BigDecimal closingBalance,
        @Schema(description = "Money that came in during the month", example = "200.00")
        BigDecimal totalIn,
        @Schema(description = "Money that went out during the month", example = "50.00")
        BigDecimal totalOut,
        @Schema(description = "How many movements the month had", example = "3")
        Integer movementCount,
        @Schema(description = "When it was asked for, in UTC", example = "2026-12-01T09:30:00Z")
        OffsetDateTime createdAt,
        @Schema(description = "When it became READY, in UTC", example = "2026-12-01T09:30:02Z")
        OffsetDateTime readyAt
) {
    // Reads the account's IBAN: the account must be loaded, or this must run inside a transaction (it is LAZY)
    public static StatementResponse from(Statement statement) {
        return new StatementResponse(
                statement.getId(),
                statement.getAccount().getIban(),
                YearMonth.from(statement.getMonth()),
                statement.getStatus(),
                statement.getOpeningBalance(),
                statement.getClosingBalance(),
                statement.getTotalIn(),
                statement.getTotalOut(),
                statement.getMovementCount(),
                statement.getCreatedAt(),
                statement.getReadyAt());
    }
}
