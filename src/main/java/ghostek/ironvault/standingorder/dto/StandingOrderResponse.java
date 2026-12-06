package ghostek.ironvault.standingorder.dto;

import ghostek.ironvault.standingorder.RunStatus;
import ghostek.ironvault.standingorder.StandingOrder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

public record StandingOrderResponse(
        Long id,
        String fromIban,
        String toIban,
        BigDecimal amount,
        String description,
        Integer dayOfMonth,
        LocalDate nextRunOn,
        LocalDate lastRunOn,
        RunStatus lastStatus,
        OffsetDateTime cancelledAt,
        OffsetDateTime createdAt
) {
    // Reads the account's IBAN, so it is called inside the transaction that loaded the order
    public static StandingOrderResponse from(StandingOrder order) {
        return new StandingOrderResponse(order.getId(), order.getAccount().getIban(), order.getToIban(),
                order.getAmount(), order.getDescription(), order.getDayOfMonth(), order.getNextRunOn(),
                order.getLastRunOn(), order.getLastStatus(), order.getCancelledAt(), order.getCreatedAt());
    }
}
