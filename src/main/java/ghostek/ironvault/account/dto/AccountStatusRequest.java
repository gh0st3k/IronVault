package ghostek.ironvault.account.dto;

import ghostek.ironvault.account.AccountStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

// The whole new state of the account's status, so PUT: sending it twice leaves the same result.
// Only ACTIVE and FROZEN are accepted here; closing is DELETE /api/accounts/{iban}
@Schema(description = "The status the account moves to")
public record AccountStatusRequest(
        @Schema(description = "FROZEN or ACTIVE; CLOSED is refused, closing is the DELETE", example = "FROZEN")
        @NotNull(message = "Status is required") AccountStatus status) {
}
