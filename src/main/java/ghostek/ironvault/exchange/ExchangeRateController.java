package ghostek.ironvault.exchange;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.exchange.dto.ExchangeRatesResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// @RestController = @Controller + @ResponseBody: what each method returns is written as JSON
@RestController
@RequestMapping("/api/exchange-rates")
@RequiredArgsConstructor
public class ExchangeRateController {

    private final ExchangeRateService exchangeRateService;

    // GET /api/exchange-rates?base=EUR: any logged-in user. The base is a filter, so it goes in the query.
    // Spring turns the text into the enum: a missing or unknown base answers 400 before this method runs
    @GetMapping
    public ExchangeRatesResponse getRates(@RequestParam AccountCurrency base) {
        return exchangeRateService.getRates(base);
    }
}
