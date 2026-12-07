package ghostek.ironvault.statement.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.account.dto.Money;
import ghostek.ironvault.statement.Statement;
import ghostek.ironvault.statement.StatementStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;

// Version 2.0 of a statement: the four figures travel with the currency of the account, as {amount, currency}.
// NON_NULL as in 1.0, so a PENDING or FAILED statement leaves them out instead of sending a Money without amount
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "A monthly statement, version 2.0. The figures are left out until it is READY")
public record StatementV2Response(
        @Schema(description = "Id of the statement", example = "1")
        Long id,
        @Schema(description = "IBAN of the account", example = "ES8099990001450000000001")
        String iban,
        @Schema(description = "Month it covers, in UTC", example = "2026-11")
        YearMonth month,
        @Schema(description = "PENDING while it is built, then READY or FAILED", example = "READY")
        StatementStatus status,
        @Schema(description = "Balance before the first day of the month")
        Money openingBalance,
        @Schema(description = "Balance after the last movement of the month")
        Money closingBalance,
        @Schema(description = "Money that came in during the month")
        Money totalIn,
        @Schema(description = "Money that went out during the month")
        Money totalOut,
        @Schema(description = "How many movements the month had", example = "3")
        Integer movementCount,
        @Schema(description = "When it was asked for, in UTC", example = "2026-12-01T09:30:00Z")
        OffsetDateTime createdAt,
        @Schema(description = "When it became READY, in UTC", example = "2026-12-01T09:30:02Z")
        OffsetDateTime readyAt
) {

    // Reads the LAZY account (its IBAN and currency), so it runs inside the service's transaction
    public static StatementV2Response from(Statement statement) {
        AccountCurrency currency = statement.getAccount().getCurrency();
        return new StatementV2Response(
                statement.getId(),
                statement.getAccount().getIban(),
                YearMonth.from(statement.getMonth()),
                statement.getStatus(),
                money(statement.getOpeningBalance(), currency),
                money(statement.getClosingBalance(), currency),
                money(statement.getTotalIn(), currency),
                money(statement.getTotalOut(), currency),
                statement.getMovementCount(),
                statement.getCreatedAt(),
                statement.getReadyAt());
    }

    // No figure yet: null, so @JsonInclude leaves the key out
    private static Money money(BigDecimal amount, AccountCurrency currency) {
        return amount == null ? null : new Money(amount, currency);
    }
}
