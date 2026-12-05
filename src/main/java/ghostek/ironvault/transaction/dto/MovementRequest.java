package ghostek.ironvault.transaction.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

// The body of a deposit or a withdrawal. @Digits matches NUMERIC(19,2): 17 digits before the point, 2 after,
// so an amount the database could not store is a 400 here and never reaches it
@Schema(description = "Amount of a deposit or a withdrawal")
public record MovementRequest(
        @NotNull(message = "Amount is required")
        @Positive(message = "Amount must be greater than zero")
        @Digits(integer = 17, fraction = 2, message = "Amount must have at most 2 decimals")
        @Schema(description = "Amount, above zero, at most two decimals", example = "25.50")
        BigDecimal amount,

        @Size(max = 255, message = "Description must be at most 255 characters")
        @Schema(description = "Free text shown in the history, optional", example = "Rent March")
        String description
) {
}
