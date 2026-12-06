package ghostek.ironvault.statement.dto;

import ghostek.ironvault.statement.Statement;
import ghostek.ironvault.statement.StatementStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;

// The figures and readyAt are null while the statement is PENDING. month is written as "2026-12"
public record StatementResponse(
        Long id,
        String iban,
        YearMonth month,
        StatementStatus status,
        BigDecimal openingBalance,
        BigDecimal closingBalance,
        BigDecimal totalIn,
        BigDecimal totalOut,
        Integer movementCount,
        OffsetDateTime createdAt,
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
