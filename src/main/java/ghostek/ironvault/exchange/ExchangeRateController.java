package ghostek.ironvault.exchange;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.exchange.dto.ExchangeRatesResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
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
    // HTTP's cache on top of ours (course page 22). The ETag is the version of the rates: the moment they were
    // fetched, which changes exactly when our cache gets new ones. A client that sends it back in If-None-Match
    // while it still matches gets 304 with no body; Spring checks that on its own when the ResponseEntity carries
    // an ETag. no-cache and not max-age as in the course: the client may keep the answer, but must ask every time,
    // or it could show rates older than ours. private: only this user's client keeps it, never a shared proxy
    @GetMapping
    public ResponseEntity<ExchangeRatesResponse> getRates(@RequestParam AccountCurrency base) {
        ExchangeRatesResponse rates = exchangeRateService.getRates(base);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noCache().cachePrivate())
                .eTag(String.valueOf(rates.fetchedAt().toInstant().toEpochMilli()))
                .body(rates);
    }

    // DELETE /api/exchange-rates: an administrator makes the bank forget the stored rates, for example when the
    // provider published a wrong one. 204 with no body, and again 204 when there was nothing to forget
    @DeleteMapping
    public ResponseEntity<Void> forgetRates() {
        exchangeRateService.forgetRates();
        return ResponseEntity.noContent().build();
    }
}
