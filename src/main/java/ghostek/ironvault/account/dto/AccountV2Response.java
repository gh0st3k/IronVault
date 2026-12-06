package ghostek.ironvault.account.dto;

import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.account.AccountType;

import java.time.OffsetDateTime;

// The account as version 2.0 shows it. The breaking change: balance and currency are one object, so a 1.0
// client reading "balance" as a number would break, and that is why it is a new version
public record AccountV2Response(
        String iban,
        AccountType type,
        AccountStatus status,
        Money balance,
        OffsetDateTime createdAt,
        Long customerId
) {
    // Built from the 1.0 response: the same service call and access rule serve both versions
    public static AccountV2Response from(AccountResponse account) {
        return new AccountV2Response(
                account.iban(),
                account.type(),
                account.status(),
                new Money(account.balance(), account.currency()),
                account.createdAt(),
                account.customerId());
    }
}
