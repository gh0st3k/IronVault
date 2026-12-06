package ghostek.ironvault.account.dto;

import ghostek.ironvault.account.AccountCurrency;

import java.math.BigDecimal;

// An amount together with its currency: in version 2.0 of the API an amount never travels without it
public record Money(BigDecimal amount, AccountCurrency currency) {
}
