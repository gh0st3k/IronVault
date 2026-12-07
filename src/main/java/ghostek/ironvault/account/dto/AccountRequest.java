package ghostek.ironvault.account.dto;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.account.AccountType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

// An unknown value such as "JPY" never gets here: Jackson cannot turn it into the enum and the answer is 400
@Schema(description = "The account to open")
public record AccountRequest(
        @NotNull(message = "Account type is required")
        @Schema(description = "Kind of account", example = "CHECKING")
        AccountType type,

        @NotNull(message = "Currency is required")
        @Schema(description = "Currency the account holds, fixed for its whole life", example = "EUR")
        AccountCurrency currency
) {
}
