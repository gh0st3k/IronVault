package ghostek.ironvault.exchange;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.exchange.dto.TotalBalanceResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// @RestController = @Controller + @ResponseBody: what each method returns is written as JSON
@RestController
@RequiredArgsConstructor
public class TotalBalanceController {

    private final TotalBalanceService totalBalanceService;

    // GET /api/customers/{id}/total-balance?currency=EUR. The currency is a choice of how to see the total, so it
    // goes in the query. Spring turns the text into the enum: a missing or unknown currency is 400 before this runs
    @GetMapping("/api/customers/{id}/total-balance")
    public TotalBalanceResponse total(@PathVariable Long id, @RequestParam AccountCurrency currency) {
        return totalBalanceService.total(id, currency);
    }
}
