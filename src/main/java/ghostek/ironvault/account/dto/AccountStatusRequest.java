package ghostek.ironvault.account.dto;

import ghostek.ironvault.account.AccountStatus;
import jakarta.validation.constraints.NotNull;

// The whole new state of the account's status, so PUT: sending it twice leaves the same result.
// Only ACTIVE and FROZEN are accepted here; closing is DELETE /api/accounts/{iban}
public record AccountStatusRequest(@NotNull(message = "Status is required") AccountStatus status) {
}
