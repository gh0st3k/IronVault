package ghostek.ironvault.exchange;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.exchange.dto.ConversionResponse;
import ghostek.ironvault.exchange.dto.ExchangeRatesResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

// @RestController = @Controller + @ResponseBody: what each method returns is written as JSON
@RestController
@RequestMapping("/api/exchange-rates")
@RequiredArgsConstructor
// @Tag groups the endpoints of the class under one heading in the API docs (course page 25)
@Tag(name = "Exchange rates", description = "Exchange rates between our currencies, cached for a minute")
public class ExchangeRateController {

    private static final String PROBLEM = "application/problem+json";

    private final ExchangeRateService exchangeRateService;
    private final ConversionService conversionService;

    // GET /api/exchange-rates?base=EUR: any logged-in user. The base is a filter, so it goes in the query.
    // Spring turns the text into the enum: a missing or unknown base answers 400 before this method runs
    // HTTP's cache on top of ours (course page 22). The ETag is the version of the rates: the moment they were
    // fetched, which changes exactly when our cache gets new ones. A client that sends it back in If-None-Match
    // while it still matches gets 304 with no body; Spring checks that on its own when the ResponseEntity carries
    // an ETag. no-cache and not max-age as in the course: the client may keep the answer, but must ask every time,
    // or it could show rates older than ours. private: only this user's client keeps it, never a shared proxy
    @Operation(summary = "Get the exchange rates from a currency",
            description = "What one unit of base buys of each of the other currencies, four decimals. Answered from a cache for a minute; the provider is retried before giving up. Send the ETag back in If-None-Match to get 304 while the rates have not changed. Any logged-in user.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The rates and when they were fetched",
                    headers = {
                            @Header(name = "ETag", description = "Version of the rates: the moment they were fetched"),
                            @Header(name = "Cache-Control", description = "no-cache, private: keep it, but ask every time")
                    },
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ExchangeRatesResponse.class))),
            @ApiResponse(responseCode = "304", description = "If-None-Match still matches: the client's copy is current, no body"),
            @ApiResponse(responseCode = "400", description = "Missing or unknown base",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "503", description = "The rate provider keeps failing. Retry-After says when to try again",
                    headers = @Header(name = "Retry-After", description = "Seconds to wait before trying again"),
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping
    public ResponseEntity<ExchangeRatesResponse> getRates(
            @Parameter(description = "Currency to convert from", example = "EUR") @RequestParam AccountCurrency base) {
        ExchangeRatesResponse rates = exchangeRateService.getRates(base);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noCache().cachePrivate())
                .eTag(String.valueOf(rates.fetchedAt().toInstant().toEpochMilli()))
                .body(rates);
    }

    // GET /api/exchange-rates/conversion?from=EUR&to=USD&amount=100.00: any logged-in user, like the rates. A GET:
    // it reads and changes nothing. Spring answers 400 by itself for a missing parameter, an amount that is not a
    // number or a currency that is not in the enum; ConversionService does it for the amount's rules
    @Operation(summary = "Convert an amount from one currency to another",
            description = "amount times the rate from the cached rates, rounded to two decimals half to even, as the total balance. The same currency gives the amount, rate 1 and no fetchedAt. Any logged-in user.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The amount, the rate used and the converted amount",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ConversionResponse.class))),
            @ApiResponse(responseCode = "400", description = "A missing parameter, an unknown currency, or an amount that is not a number, not positive, with more than two decimals or more than 17 integer digits",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "503", description = "The rate provider keeps failing. Retry-After says when to try again",
                    headers = @Header(name = "Retry-After", description = "Seconds to wait before trying again"),
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/conversion")
    public ConversionResponse convert(
            @Parameter(description = "Currency of the amount", example = "EUR") @RequestParam AccountCurrency from,
            @Parameter(description = "Currency to convert to", example = "USD") @RequestParam AccountCurrency to,
            @Parameter(description = "Amount to convert, greater than zero, at most 17 integer digits and two decimals", example = "100.00")
            @RequestParam BigDecimal amount) {
        return conversionService.convert(from, to, amount);
    }

    // DELETE /api/exchange-rates: an administrator makes the bank forget the stored rates, for example when the
    // provider published a wrong one. 204 with no body, and again 204 when there was nothing to forget
    @Operation(summary = "Make the bank fetch the exchange rates again",
            description = "Empties the stored rates of every base, so the next request asks the provider. Repeating it is safe. Admin only.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "The stored rates are gone, or there were none"),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is not an admin",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @DeleteMapping
    public ResponseEntity<Void> forgetRates() {
        exchangeRateService.forgetRates();
        return ResponseEntity.noContent().build();
    }
}
