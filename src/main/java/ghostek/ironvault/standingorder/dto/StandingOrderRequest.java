package ghostek.ironvault.standingorder.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

// The body of POST /api/accounts/{iban}/standing-orders. The source account is the one in the path.
// Same rules as a transfer, plus the day of the month
public record StandingOrderRequest(
        @NotBlank(message = "Destination IBAN is required")
        String toIban,

        @NotNull(message = "Amount is required")
        @Positive(message = "Amount must be greater than zero")
        @Digits(integer = 17, fraction = 2, message = "Amount must have at most 2 decimals")
        BigDecimal amount,

        @Size(max = 255, message = "Description must be at most 255 characters")
        String description,

        // Up to 28, so every month has that day, February included
        @NotNull(message = "Day of the month is required")
        @Min(value = 1, message = "Day of the month must be between 1 and 28")
        @Max(value = 28, message = "Day of the month must be between 1 and 28")
        Integer dayOfMonth
) {
}
