package ghostek.ironvault.card.dto;

import ghostek.ironvault.card.Card;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

// The part of a card a JSON Patch may change. The patch runs on this record as JSON, never on the card, so it
// cannot reach the number, the status or the expiry
@Schema(description = "The limits of a card a JSON Patch may change")
public record CardLimits(
        @NotNull(message = "Daily limit is required")
        @DecimalMin(value = "1.00", message = "Daily limit must be at least 1.00")
        @DecimalMax(value = "5000.00", message = "Daily limit must be at most 5000.00")
        @Digits(integer = 17, fraction = 2, message = "Daily limit must have at most 2 decimals")
        @Schema(description = "Most the card may spend in a day, from 1.00 to 5000.00", example = "250.00")
        BigDecimal dailyLimit
) {

    public static CardLimits from(Card card) {
        return new CardLimits(card.getDailyLimit());
    }
}
