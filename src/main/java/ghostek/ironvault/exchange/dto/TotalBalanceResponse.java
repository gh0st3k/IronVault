package ghostek.ironvault.exchange.dto;

import ghostek.ironvault.account.AccountCurrency;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

// accounts is how many accounts were added up. fetchedAt is the time of the oldest rate used, null when every
// account was already in the asked currency
public record TotalBalanceResponse(
        AccountCurrency currency,
        BigDecimal total,
        int accounts,
        OffsetDateTime fetchedAt
) {
}
