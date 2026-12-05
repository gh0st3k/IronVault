package ghostek.ironvault.account.dto;

import com.fasterxml.jackson.annotation.JsonView;
import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.account.AccountType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

// No id or version: the IBAN is all the client needs to find the account again.
// @JsonView puts each field in a view; a field without one is left out of every view, so all of them carry one
public record AccountResponse(
        @JsonView(AccountViews.Summary.class) String iban,
        @JsonView(AccountViews.Summary.class) AccountType type,
        @JsonView(AccountViews.Summary.class) AccountCurrency currency,
        @JsonView(AccountViews.Summary.class) BigDecimal balance,
        @JsonView(AccountViews.Summary.class) AccountStatus status,
        @JsonView(AccountViews.Detail.class) OffsetDateTime createdAt,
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
