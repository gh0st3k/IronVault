package ghostek.ironvault.exchange;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.exchange.dto.TotalBalanceResponse;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// @RestController = @Controller + @ResponseBody: what each method returns is written as JSON
@RestController
@RequiredArgsConstructor
// The same heading as ExchangeRateController: the total is the rates put to use
@Tag(name = "Exchange rates", description = "Exchange rates between our currencies, cached for a minute")
public class TotalBalanceController {

    private static final String PROBLEM = "application/problem+json";

    private final TotalBalanceService totalBalanceService;

    // GET /api/customers/{id}/total-balance?currency=EUR. The currency is a choice of how to see the total, so it
    // goes in the query. Spring turns the text into the enum: a missing or unknown currency is 400 before this runs
    @Operation(summary = "Get a customer's total balance in one currency",
            description = "The open and frozen accounts added up; those in another currency are converted with the cached rates and the total is rounded once, half to even. The customer themselves or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The total, how many accounts went into it and the oldest rate used",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = TotalBalanceResponse.class))),
            @ApiResponse(responseCode = "400", description = "Missing or unknown currency",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "Another customer's total",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "503", description = "The rate provider keeps failing. Retry-After says when to try again",
                    headers = @Header(name = "Retry-After", description = "Seconds to wait before trying again"),
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/api/customers/{id}/total-balance")
    public TotalBalanceResponse total(@Parameter(description = "Id of the customer", example = "1") @PathVariable Long id,
                                      @Parameter(description = "Currency of the total", example = "EUR")
                                      @RequestParam AccountCurrency currency) {
        return totalBalanceService.total(id, currency);
    }
}
