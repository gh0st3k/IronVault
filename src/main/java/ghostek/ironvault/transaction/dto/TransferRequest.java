package ghostek.ironvault.transaction.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

// The body of POST /api/transfers. The Idempotency-Key travels in a header, not here: it identifies the
// request, it is not part of the transfer
@Schema(description = "The transfer to make")
public record TransferRequest(
        @NotBlank(message = "Source IBAN is required")
        @Schema(description = "Account the money leaves, must belong to the caller", example = "ES9121000418450200051332")
        String fromIban,

        @NotBlank(message = "Destination IBAN is required")
        @Schema(description = "Account the money goes to, anyone's", example = "ES7921000813610123456789")
        String toIban,

        @NotNull(message = "Amount is required")
        @Positive(message = "Amount must be greater than zero")
        @Digits(integer = 17, fraction = 2, message = "Amount must have at most 2 decimals")
        @Schema(description = "Amount, above zero, at most two decimals", example = "25.50")
        BigDecimal amount,

        @Size(max = 255, message = "Description must be at most 255 characters")
        @Schema(description = "Free text, optional", example = "Dinner")
        String description
) {
}
