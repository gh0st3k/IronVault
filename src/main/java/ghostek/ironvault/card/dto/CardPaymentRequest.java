package ghostek.ironvault.card.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

// The amount has the rules and messages of every movement (MovementRequest)
@Schema(description = "A payment with a card")
public record CardPaymentRequest(
        @NotNull(message = "Amount is required")
        @Positive(message = "Amount must be greater than zero")
        @Digits(integer = 17, fraction = 2, message = "Amount must have at most 2 decimals")
        @Schema(description = "Amount, above zero, at most two decimals", example = "25.50")
        BigDecimal amount,

        @NotBlank(message = "Merchant is required")
        @Size(max = 100, message = "Merchant must be at most 100 characters")
        @Schema(description = "Where the card paid; it is the description of the movement", example = "Cafe Central")
        String merchant
) {
}
