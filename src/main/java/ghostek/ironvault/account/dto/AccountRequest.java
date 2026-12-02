package ghostek.ironvault.account.dto;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.account.AccountType;
import jakarta.validation.constraints.NotNull;

// An unknown value such as "JPY" never gets here: Jackson cannot turn it into the enum and the answer is 400
public record AccountRequest(
        @NotNull(message = "Account type is required")
        AccountType type,

        @NotNull(message = "Currency is required")
        AccountCurrency currency
) {
}
