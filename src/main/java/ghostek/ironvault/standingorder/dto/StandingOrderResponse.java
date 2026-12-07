package ghostek.ironvault.standingorder.dto;

import ghostek.ironvault.standingorder.RunStatus;
import ghostek.ironvault.standingorder.StandingOrder;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Schema(description = "A standing order")
public record StandingOrderResponse(
        @Schema(description = "Id of the order", example = "1")
        Long id,
        @Schema(description = "Account that pays", example = "ES8099990001450000000001")
        String fromIban,
        @Schema(description = "Account the money goes to", example = "ES7921000813610123456789")
        String toIban,
        @Schema(description = "Amount of each payment, two decimals", example = "450.00")
        BigDecimal amount,
        @Schema(description = "Free text, may be null", example = "Rent")
        String description,
        @Schema(description = "Day of the month it is paid, 1 to 28", example = "1")
        Integer dayOfMonth,
        @Schema(description = "Next date it will be paid", example = "2027-01-01")
        LocalDate nextRunOn,
        @Schema(description = "Last date it was tried; null before the first", example = "2026-12-01")
        LocalDate lastRunOn,
        @Schema(description = "How the last run went, PAID or FAILED; null before the first", example = "PAID")
        RunStatus lastStatus,
        @Schema(description = "When it was cancelled, in UTC; null while active")
        OffsetDateTime cancelledAt,
        @Schema(description = "When it was set up, in UTC", example = "2026-11-20T10:00:00Z")
        OffsetDateTime createdAt
) {
    // Reads the account's IBAN, so it is called inside the transaction that loaded the order
    public static StandingOrderResponse from(StandingOrder order) {
        return new StandingOrderResponse(order.getId(), order.getAccount().getIban(), order.getToIban(),
                order.getAmount(), order.getDescription(), order.getDayOfMonth(), order.getNextRunOn(),
                order.getLastRunOn(), order.getLastStatus(), order.getCancelledAt(), order.getCreatedAt());
    }
}
