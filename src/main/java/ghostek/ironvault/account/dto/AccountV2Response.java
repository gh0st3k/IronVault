package ghostek.ironvault.account.dto;

import ghostek.ironvault.account.Account;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.account.AccountType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

// The account as version 2.0 shows it. The breaking change: balance and currency are one object, so a 1.0
// client reading "balance" as a number would break, and that is why it is a new version
@Schema(description = "An account as version 2.0 shows it: the balance travels with its currency")
public record AccountV2Response(
        @Schema(description = "IBAN of the account, in one form without spaces", example = "ES8099990001450000000001")
        String iban,
        @Schema(description = "Kind of account", example = "CHECKING")
        AccountType type,
        @Schema(description = "ACTIVE, FROZEN or CLOSED", example = "ACTIVE")
        AccountStatus status,
        @Schema(description = "Current balance with its currency")
        Money balance,
        @Schema(description = "When it was opened, in UTC", example = "2026-12-01T09:30:00Z")
        OffsetDateTime createdAt,
        @Schema(description = "Id of the owner", example = "1")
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
