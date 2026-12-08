package ghostek.ironvault.exchange;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.common.exception.InvalidInputException;
import ghostek.ironvault.exchange.dto.ConversionResponse;
import ghostek.ironvault.exchange.dto.ExchangeRatesResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

// Converts one amount with the bank's rates and rounding, so no client has to do the sum. It is a bean of its
// own on purpose: @Cacheable works through the proxy Spring puts around ExchangeRateService, and a call from
// inside that class would not go through it, so every conversion would ask the provider (course pages 20 and 22).
// Called from here, getRates is answered by the cache, as for TotalBalanceService
@Service
@RequiredArgsConstructor
public class ConversionService {

    private static final BigDecimal SAME_CURRENCY = new BigDecimal("1.0000");
    // The largest amount a NUMERIC(19,2) column holds: 17 integer digits and 2 decimals
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("99999999999999999.99");

    private final ExchangeRateService exchangeRateService;

    public ConversionResponse convert(AccountCurrency from, AccountCurrency to, BigDecimal amount) {
        if (amount.signum() <= 0) {
            throw new InvalidInputException("Amount must be greater than zero");
        }
        // As @Digits counts them: trailing zeros are not decimals, so 1.50 and 1.500 are both fine
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new InvalidInputException("Amount must have at most two decimals");
        }
        // Without a bound, 1e100000 came back as a 100 KB number and 1e2147483647 failed in setScale with a 500.
        // compareTo and not @Digits: @Digits counts integer digits as precision - scale in an int, which overflows
        // for 1e2147483647 and lets it through
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new InvalidInputException("Amount must have at most 17 digits before the decimal point");
        }
        // Nothing to convert, and no rate to ask for, as in the total balance
        if (from == to) {
            return new ConversionResponse(from, to, amount, SAME_CURRENCY,
                    amount.setScale(2, RoundingMode.HALF_EVEN), null);
        }
        // A provider that stays down ends in the 503 with Retry-After the rates already give
        ExchangeRatesResponse rates = exchangeRateService.getRates(from);
        BigDecimal rate = rates.rates().get(to);
        // HALF_EVEN, the banker's rounding of the total balance: halves go to the even digit, not all up
        BigDecimal converted = amount.multiply(rate).setScale(2, RoundingMode.HALF_EVEN);
        return new ConversionResponse(from, to, amount, rate, converted, rates.fetchedAt());
    }
}
