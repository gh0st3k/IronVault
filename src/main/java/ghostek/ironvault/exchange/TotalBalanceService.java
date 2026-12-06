package ghostek.ironvault.exchange;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.account.AccountService;
import ghostek.ironvault.account.AccountStatus;
import ghostek.ironvault.account.dto.AccountResponse;
import ghostek.ironvault.exchange.dto.ExchangeRatesResponse;
import ghostek.ironvault.exchange.dto.TotalBalanceResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.List;

// Composes two modules through their services, without either knowing the other: the customer's accounts and
// the cached exchange rates (course pages 22 and 29)
@Service
@RequiredArgsConstructor
public class TotalBalanceService {

    private final AccountService accountService;
    private final ExchangeRateService exchangeRateService;

    // The customer or an admin, the same rule as the account list it reads. A closed account holds no money and
    // is left out; a frozen one still holds it, so it counts
    @PreAuthorize("hasRole('ADMIN') or #customerId.toString() == authentication.name")
    public TotalBalanceResponse total(Long customerId, AccountCurrency currency) {
        List<AccountResponse> accounts = accountService.listByCustomer(customerId).stream()
                .filter(account -> account.status() != AccountStatus.CLOSED)
                .toList();

        BigDecimal total = BigDecimal.ZERO;
        OffsetDateTime oldestRate = null;
        for (AccountResponse account : accounts) {
            if (account.currency() == currency) {
                total = total.add(account.balance());
                continue;
            }
            // The rates from the account's currency; answered from the cache most of the time. A provider that
            // stays down ends in the 503 with Retry-After the exchange endpoint already gives
            ExchangeRatesResponse rates = exchangeRateService.getRates(account.currency());
            total = total.add(account.balance().multiply(rates.rates().get(currency)));
            if (oldestRate == null || rates.fetchedAt().isBefore(oldestRate)) {
                oldestRate = rates.fetchedAt();
            }
        }
        // Rounded once, at the end: rounding each converted balance would add up small errors. HALF_EVEN, the
        // banker's rounding, sends halves to the even digit so they do not all go up
        return new TotalBalanceResponse(currency, total.setScale(2, RoundingMode.HALF_EVEN), accounts.size(),
                oldestRate);
    }
}
