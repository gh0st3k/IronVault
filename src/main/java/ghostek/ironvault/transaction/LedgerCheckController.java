package ghostek.ironvault.transaction;

import ghostek.ironvault.transaction.dto.LedgerCheckResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// @RestController = @Controller + @ResponseBody: what each method returns is written as JSON
@RestController
@RequestMapping("/api/ledger-check")
@RequiredArgsConstructor
// @Tag groups the endpoints of the class under one heading in the API docs (course page 25)
@Tag(name = "Ledger check", description = "Whether every balance matches its ledger, for administrators")
public class LedgerCheckController {

    private static final String PROBLEM = "application/problem+json";

    private final LedgerCheckService ledgerCheckService;

    // GET /api/ledger-check: runs the nightly check now. GET because it only reads and changes nothing
    @Operation(summary = "Check that every balance matches its ledger",
            description = "Compares the balance of every account that has movements with the balanceAfter of its newest one. Reports, never repairs. Admin only.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The result: consistent, and the accounts that do not match",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = LedgerCheckResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is not an admin",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping
    public LedgerCheckResponse check() {
        return ledgerCheckService.checkAsAdmin();
    }
}
