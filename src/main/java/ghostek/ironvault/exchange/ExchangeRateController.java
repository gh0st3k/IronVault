package ghostek.ironvault.exchange;

import ghostek.ironvault.account.AccountCurrency;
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
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// @RestController = @Controller + @ResponseBody: what each method returns is written as JSON
@RestController
@RequestMapping("/api/exchange-rates")
@RequiredArgsConstructor
// @Tag groups the endpoints of the class under one heading in the API docs (course page 25)
@Tag(name = "Exchange rates", description = "Exchange rates between our currencies, cached for a minute")
public class ExchangeRateController {

    private static final String PROBLEM = "application/problem+json";

    private final ExchangeRateService exchangeRateService;

    // GET /api/exchange-rates?base=EUR: any logged-in user. The base is a filter, so it goes in the query.
    // Spring turns the text into the enum: a missing or unknown base answers 400 before this method runs
    @Operation(summary = "Get the exchange rates from a currency",
            description = "What one unit of base buys of each of the other currencies, four decimals. Answered from a cache for a minute; the provider is retried before giving up. Any logged-in user.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The rates and when they were fetched",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = ExchangeRatesResponse.class))),
            @ApiResponse(responseCode = "400", description = "Missing or unknown base",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "503", description = "The rate provider keeps failing. Retry-After says when to try again",
                    headers = @Header(name = "Retry-After", description = "Seconds to wait before trying again"),
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping
    public ExchangeRatesResponse getRates(
            @Parameter(description = "Currency to convert from", example = "EUR") @RequestParam AccountCurrency base) {
        return exchangeRateService.getRates(base);
    }
}
