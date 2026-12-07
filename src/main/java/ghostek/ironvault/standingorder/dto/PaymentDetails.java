package ghostek.ironvault.standingorder.dto;

import ghostek.ironvault.standingorder.StandingOrder;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

// The part of a standing order that PATCH /api/standing-orders/{id} may change. The JSON Patch is applied to this
// view, never to the entity, so a patch cannot reach the destination, the day or the runs. Same rules and messages
// as in StandingOrderRequest, checked on the result of the patch
@Schema(description = "The payment details a JSON Patch may change")
public record PaymentDetails(
        @NotNull(message = "Amount is required")
        @Positive(message = "Amount must be greater than zero")
        @Digits(integer = 17, fraction = 2, message = "Amount must have at most 2 decimals")
        @Schema(description = "Amount of each payment, above zero, at most two decimals", example = "20.00")
        BigDecimal amount,

        @Size(max = 255, message = "Description must be at most 255 characters")
        @Schema(description = "Free text, optional", example = "Rent")
        String description
) {

    public static PaymentDetails from(StandingOrder order) {
        return new PaymentDetails(order.getAmount(), order.getDescription());
    }
}
