package ghostek.ironvault.account.dto;

import com.fasterxml.jackson.annotation.JsonView;
import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.account.AccountType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

// No id or version: the IBAN is all the client needs to find the account again.
// @JsonView puts each field in a view; a field without one is left out of every view, so all of them carry one
@Schema(description = "An account. Lists show the summary view; one account shows the detail view too")
public record AccountResponse(
        @Schema(description = "IBAN of the account, in one form without spaces", example = "ES8099990001450000000001")
        @JsonView(AccountViews.Summary.class) String iban,
        @Schema(description = "Kind of account", example = "CHECKING")
        @JsonView(AccountViews.Summary.class) AccountType type,
        @Schema(description = "Currency of the balance", example = "EUR")
        @JsonView(AccountViews.Summary.class) AccountCurrency currency,
        @Schema(description = "Current balance, two decimals", example = "1250.00")
        @JsonView(AccountViews.Summary.class) BigDecimal balance,
        @Schema(description = "ACTIVE, FROZEN or CLOSED", example = "ACTIVE")
        @JsonView(AccountViews.Summary.class) AccountStatus status,
        @Schema(description = "When it was opened, in UTC; only in the detail view", example = "2026-12-01T09:30:00Z")
        @JsonView(AccountViews.Detail.class) OffsetDateTime createdAt,
        @Schema(description = "Id of the owner; only in the detail view", example = "1")
        @JsonView(AccountViews.Detail.class) Long customerId
) {
    public static AccountResponse from(Account account) {
        return new AccountResponse(
                account.getIban(),
                account.getType(),
                account.getCurrency(),
                account.getBalance(),
                account.getStatus(),
                account.getCreatedAt(),
                // Only the id of the owner: the customer's own data stays in the customer module
                account.getCustomer().getId());
    }
}
