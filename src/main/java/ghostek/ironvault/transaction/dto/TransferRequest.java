package ghostek.ironvault.transaction.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

// The body of POST /api/transfers. The Idempotency-Key travels in a header, not here: it identifies the
// request, it is not part of the transfer
public record TransferRequest(
        @NotBlank(message = "Source IBAN is required")
        String fromIban,

        @NotBlank(message = "Destination IBAN is required")
        String toIban,

        @NotNull(message = "Amount is required")
        @Positive(message = "Amount must be greater than zero")
        @Digits(integer = 17, fraction = 2, message = "Amount must have at most 2 decimals")
        BigDecimal amount,

        @Size(max = 255, message = "Description must be at most 255 characters")
        String description
) {
}
