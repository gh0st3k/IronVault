package ghostek.ironvault.exchange.dto;

import ghostek.ironvault.account.AccountCurrency;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

// accounts is how many accounts were added up. fetchedAt is the time of the oldest rate used, null when every
// account was already in the asked currency
@Schema(description = "A customer's balance in one currency")
public record TotalBalanceResponse(
        @Schema(description = "Currency of the total", example = "EUR")
        AccountCurrency currency,
        @Schema(description = "The open and frozen accounts added up, two decimals", example = "1730.45")
        BigDecimal total,
        @Schema(description = "How many accounts went into the total", example = "3")
        int accounts,
        @Schema(description = "Oldest rate used, in UTC; null when nothing was converted", example = "2026-12-07T09:30:00Z")
        OffsetDateTime fetchedAt
) {
}
