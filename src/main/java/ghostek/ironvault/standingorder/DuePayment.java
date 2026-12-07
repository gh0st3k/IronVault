package ghostek.ironvault.standingorder;

import java.math.BigDecimal;
import java.time.LocalDate;

// What the job needs to pay one order, read in one short transaction: no entity leaves it
public record DuePayment(
        Long orderId,
        Long customerId,
        String fromIban,
        String toIban,
        BigDecimal amount,
        String description,
        LocalDate runOn
) {
    static DuePayment from(StandingOrder order) {
        return new DuePayment(order.getId(), order.getAccount().getCustomer().getId(), order.getAccount().getIban(),
                order.getToIban(), order.getAmount(), order.getDescription(), order.getNextRunOn());
    }
}
