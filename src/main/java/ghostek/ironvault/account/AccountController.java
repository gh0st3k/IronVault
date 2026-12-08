package ghostek.ironvault.account;

import com.fasterxml.jackson.annotation.JsonView;
import ghostek.ironvault.account.dto.AccountRequest;
import ghostek.ironvault.account.dto.AccountResponse;
import ghostek.ironvault.account.dto.AccountStatusRequest;
import ghostek.ironvault.account.dto.AccountTotal;
import ghostek.ironvault.account.dto.AccountV2Response;
import ghostek.ironvault.account.dto.AccountViews;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

// @RestController = @Controller + @ResponseBody: what each method returns is written as JSON
@RestController
// "/api" only: accounts are created under their customer but read by IBAN, two different paths
@RequestMapping("/api")
@RequiredArgsConstructor
// @Tag groups the endpoints of the class under one heading in the API docs (course page 25)
@Tag(name = "Accounts", description = "Open, read and close bank accounts")
public class AccountController {

    private static final String PROBLEM = "application/problem+json";

    private final AccountService accountService;

    // POST /api/customers/{customerId}/accounts: the account belongs to that customer.
    // @Valid answers 400 before the service runs if type or currency is missing.
    // @JsonView on the method picks which fields of the body Jackson writes: here the full detail
    // The request body is described in @Operation with the swagger @RequestBody, written in full because Spring's
    // @RequestBody on the parameter has the same name. @ExampleObject puts a whole example body in the docs
    @Operation(summary = "Open an account",
            description = "Opens a CHECKING or SAVINGS account in EUR, USD or GBP for the customer, with a new IBAN and a zero balance. The customer themselves or an admin.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                    mediaType = "application/json", schema = @Schema(implementation = AccountRequest.class),
                    examples = @ExampleObject(name = "checkingInEur", summary = "A checking account in euros", value = """
                            {"type": "CHECKING", "currency": "EUR"}"""))))
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Account opened. Location points to it",
                    headers = @Header(name = "Location", description = "URL of the account, /api/accounts/{iban}"),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AccountResponse.class),
                            examples = @ExampleObject(name = "opened", summary = "A new account, empty and active", value = """
                                    {"iban": "ES8099990001450000000001", "type": "CHECKING", "currency": "EUR", "balance": 0,
                                     "status": "ACTIVE", "createdAt": "2026-12-08T15:57:10Z", "customerId": 1}"""))),
            @ApiResponse(responseCode = "400", description = "Missing type or currency, or a value that is not one of them",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is another customer",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No customer with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "The customer is closed",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PostMapping("/customers/{customerId}/accounts")
    @JsonView(AccountViews.Detail.class)
    public ResponseEntity<AccountResponse> open(
            @Parameter(description = "Id of the customer", example = "1") @PathVariable Long customerId,
                                                @Valid @RequestBody AccountRequest request) {
        AccountResponse created = accountService.open(customerId, request);

        // 201 Created + Location. The new account lives at /api/accounts/{iban}, not under the request URL,
        // so we start from the context path instead of fromCurrentRequest()
        URI location = ServletUriComponentsBuilder
                .fromCurrentContextPath()
                .path("/api/accounts/{iban}")
                .buildAndExpand(created.iban())
                .toUri();

        return ResponseEntity
                .created(location)
                .body(created);
    }

    // GET /api/customers/{customerId}/accounts: 200 with the list, [] when the customer has none.
    // A list only needs the summary of each account
    @Operation(summary = "List a customer's accounts",
            description = "Every account of the customer, closed ones included, in a short view. The customer themselves or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The accounts, [] when there are none",
                    content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = AccountResponse.class)))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is another customer",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No customer with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/customers/{customerId}/accounts")
    @JsonView(AccountViews.Summary.class)
    public List<AccountResponse> listByCustomer(
            @Parameter(description = "Id of the customer", example = "1") @PathVariable Long customerId) {
        return accountService.listByCustomer(customerId);
    }

    // GET /api/accounts?status=FROZEN&type=SAVINGS&currency=EUR&page=0&size=20: the filters are optional and go in
    // the query. Spring turns the text into the enums, so an unknown value is 400 before this runs. No @JsonView, so
    // every field is written, and no version: it answers the same in 1.0 and 2.0, as the list of a customer's accounts
    @Operation(summary = "Search the accounts of the bank",
            description = "Optional filters by status, type and currency, combined with and; none gives every account, the closed ones too. By id, 20 per page by default. Admin only.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "One page of accounts",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PagedModel.class))),
            @ApiResponse(responseCode = "400", description = "A status, type or currency that does not exist",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is not an admin",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/accounts")
    public PagedModel<AccountResponse> search(
            @Parameter(description = "Only accounts in this status", example = "FROZEN") @RequestParam(required = false) AccountStatus status,
            @Parameter(description = "Only accounts of this type", example = "SAVINGS") @RequestParam(required = false) AccountType type,
            @Parameter(description = "Only accounts in this currency", example = "EUR") @RequestParam(required = false) AccountCurrency currency,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return new PagedModel<>(accountService.search(status, type, currency, pageable));
    }

    // GET /api/account-totals: one element per currency. No version: each element already carries its currency
    // next to its number, so it answers the same in 1.0 and 2.0
    @Operation(summary = "Get the money the bank holds per currency",
            description = "One element per currency with at least one active or frozen account: how many and their balances added up, in currency order. [] when there is none. Admin only.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The totals, in currency order",
                    content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = AccountTotal.class)))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is not an admin",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/account-totals")
    public List<AccountTotal> totals() {
        return accountService.totals();
    }

    // GET /api/accounts/{iban}: 200 with the account, or 404 as ProblemDetail.
    // version = "1.0": Spring calls this method only for version 1.0 of the API-Version header, which is also
    // the default when the header is missing (common.config.ApiVersionConfig, course page 21)
    @Operation(summary = "Get an account by IBAN, version 1.0",
            description = "The owner or an admin. Two versions, chosen with the API-Version header: 1.0 (the default, deprecated) with balance and currency apart, 2.0 with balance as {amount, currency}.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Account found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AccountResponse.class))),
            @ApiResponse(responseCode = "400", description = "An API-Version no endpoint serves",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the account (also for an IBAN that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No account with that IBAN (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping(path = "/accounts/{iban}", version = "1.0")
    @JsonView(AccountViews.Detail.class)
    public AccountResponse getByIban(
            @Parameter(description = "IBAN of the account", example = "ES8099990001450000000001") @PathVariable String iban) {
        return accountService.getByIban(iban);
    }

    // The same account in version 2.0, where balance and currency are one object. Same service call, so the
    // same access rule and the same 404
    @Operation(summary = "Get an account by IBAN, version 2.0",
            description = "Sent with API-Version: 2.0. The same account, with balance and currency in one object.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Account found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AccountV2Response.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the account (also for an IBAN that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No account with that IBAN (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping(path = "/accounts/{iban}", version = "2.0")
    public AccountV2Response getByIbanV2(
            @Parameter(description = "IBAN of the account", example = "ES8099990001450000000001") @PathVariable String iban) {
        return AccountV2Response.from(accountService.getByIban(iban));
    }

    // PUT /api/accounts/{iban}/status: an admin freezes or unfreezes the account. 200 with the detail view.
    // @Valid answers 400 if status is missing, and Jackson answers 400 for a value that is not an AccountStatus
    @Operation(summary = "Freeze or unfreeze an account",
            description = "Admin only, not even the owner. FROZEN keeps the balance and refuses deposits, withdrawals, transfers in and out and new cards with 409 until it is ACTIVE again. The same status again is 200 and changes nothing.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                    mediaType = "application/json", schema = @Schema(implementation = AccountStatusRequest.class),
                    examples = @ExampleObject(name = "freeze", summary = "Freeze the account", value = """
                            {"status": "FROZEN"}"""))))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The account with its new status (detail view)",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = AccountResponse.class))),
            @ApiResponse(responseCode = "400", description = "Missing or unknown status, or CLOSED (closing is the DELETE)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(name = "closedByStatus", summary = "CLOSED in the body", value = """
                                    {"title": "Invalid input", "status": 400,
                                     "detail": "An account is closed with DELETE /api/accounts/{iban}, not with a status",
                                     "instance": "/api/accounts/ES8099990001450000000001/status"}"""))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is not an admin",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No account with that IBAN",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "The account is closed: closing is final",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PutMapping("/accounts/{iban}/status")
    @JsonView(AccountViews.Detail.class)
    public AccountResponse changeStatus(
            @Parameter(description = "IBAN of the account", example = "ES8099990001450000000001") @PathVariable String iban,
            @Valid @RequestBody AccountStatusRequest request) {
        return accountService.changeStatus(iban, request.status());
    }

    // DELETE /api/accounts/{iban}: closes the account and keeps the record. 204 also when it was already
    // closed (DELETE is idempotent); 409 if it still has money or is frozen; 404 for an unknown IBAN
    @Operation(summary = "Close an account",
            description = "The account stays as a CLOSED record and its cards are cancelled. Only an empty account that is not frozen can close. The owner or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Closed, also when it already was"),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the account (also for an IBAN that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No account with that IBAN (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "The balance is not zero, or the account is frozen",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class),
                            examples = {
                                    @ExampleObject(name = "hasABalance", summary = "Money still in the account", value = """
                                            {"title": "Business rule violated", "status": 409,
                                             "detail": "Account ES8099990001450000000001 has a balance and cannot be closed",
                                             "instance": "/api/accounts/ES8099990001450000000001"}"""),
                                    @ExampleObject(name = "frozen", summary = "A frozen account", value = """
                                            {"title": "Business rule violated", "status": 409,
                                             "detail": "Account ES8099990001450000000001 is frozen and cannot be closed",
                                             "instance": "/api/accounts/ES8099990001450000000001"}""")}))
    })
    @DeleteMapping("/accounts/{iban}")
    public ResponseEntity<Void> close(
            @Parameter(description = "IBAN of the account", example = "ES8099990001450000000001") @PathVariable String iban) {
        accountService.close(iban);
        return ResponseEntity.noContent().build();
    }
}
