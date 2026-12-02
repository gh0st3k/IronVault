package ghostek.ironvault.account.dto;

import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.account.AccountType;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

// No id, version or customer data: the IBAN is all the client needs to find the account again
public record AccountResponse(
        String iban,
        AccountType type,
        AccountCurrency currency,
        BigDecimal balance,
        AccountStatus status,
        OffsetDateTime createdAt
) {
    public static AccountResponse from(Account account) {
        return new AccountResponse(
                account.getIban(),
                account.getType(),
                account.getCurrency(),
                account.getBalance(),
                account.getStatus(),
                account.getCreatedAt());
    }
}
