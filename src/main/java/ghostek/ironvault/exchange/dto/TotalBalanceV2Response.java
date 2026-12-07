package ghostek.ironvault.exchange.dto;

import ghostek.ironvault.account.dto.Money;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

// The total as version 2.0 shows it: the amount travels with its currency, as the account in 2.0 does, so there is
// no currency at the top. A 1.0 client reading "total" as a number would break, and that is why it is a new version
@Schema(description = "A customer's balance in one currency, as version 2.0 shows it: the total travels with its currency")
public record TotalBalanceV2Response(
        @Schema(description = "The open and frozen accounts added up, with the currency asked for")
        Money total,
        @Schema(description = "How many accounts went into the total", example = "3")
        int accounts,
        @Schema(description = "Oldest rate used, in UTC; null when nothing was converted", example = "2026-12-07T09:30:00Z")
        OffsetDateTime fetchedAt
) {

    // Built from the 1.0 response: the same service call and access rule serve both versions
    public static TotalBalanceV2Response from(TotalBalanceResponse total) {
        return new TotalBalanceV2Response(new Money(total.total(), total.currency()), total.accounts(),
                total.fetchedAt());
    }
}
