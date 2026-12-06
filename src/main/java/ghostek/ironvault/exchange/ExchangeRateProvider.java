package ghostek.ironvault.exchange;

import ghostek.ironvault.account.AccountCurrency;

import java.math.BigDecimal;
import java.util.Map;

// The external service that knows the exchange rates. Behind an interface, so a real HTTP client could
// replace the mock without touching the code that calls it
public interface ExchangeRateProvider {

    // How much one unit of base is worth in each of the other currencies. The base itself is not in the map
    Map<AccountCurrency, BigDecimal> fetchRates(AccountCurrency base);
}
