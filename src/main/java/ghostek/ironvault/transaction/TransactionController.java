package ghostek.ironvault.transaction;

import ghostek.ironvault.transaction.dto.MovementRequest;
import ghostek.ironvault.transaction.dto.TransactionFeed;
import ghostek.ironvault.transaction.dto.TransactionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.UUID;
import java.util.function.Supplier;

// A deposit or a withdrawal is a new resource, a movement of the ledger: POST answers 201 with its Location
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
// @Tag groups the endpoints of the class under one heading in the API docs (course page 25)
@Tag(name = "Transactions", description = "Deposits, withdrawals and the movement history of an account")
public class TransactionController {

    private static final String PROBLEM = "application/problem+json";
    private static final String JSON = "application/json";
    // Optional here, unlike transfers, so clients written before it keep working (#374)
    private static final String IDEMPOTENCY_KEY = "Optional UUID chosen by the client. The same key with the same movement is answered once";

    private final TransactionService transactionService;

    @Operation(summary = "Deposit money",
            description = "Adds money to the account and writes a DEPOSIT movement. Only the owner of the account may do it, not even an admin. With an Idempotency-Key, sending the same deposit again answers the movement already made and adds nothing.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Movement recorded, Location points to it",
                    headers = @Header(name = "Location", description = "URL of the new movement, /api/transactions/{id}"),
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = TransactionResponse.class))),
            @ApiResponse(responseCode = "400", description = "Amount is missing, zero, negative or has more than two decimals",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the account",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "The account is frozen or closed",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "The Idempotency-Key was already used for another movement",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PostMapping("/accounts/{iban}/deposits")
    public ResponseEntity<TransactionResponse> deposit(
            @Parameter(description = "IBAN of the account", example = "ES9121000418450200051332") @PathVariable String iban,
            @Parameter(description = IDEMPOTENCY_KEY) @RequestHeader(value = "Idempotency-Key", required = false) UUID idempotencyKey,
            @Valid @RequestBody MovementRequest request) {
        return created(once(iban, idempotencyKey, TransactionType.DEPOSIT, request,
                () -> transactionService.deposit(iban, idempotencyKey, request)));
    }

    @Operation(summary = "Withdraw money",
            description = "Takes money out of the account and writes a WITHDRAWAL movement. Only the owner of the account may do it. The balance never goes below zero. With an Idempotency-Key, sending the same withdrawal again answers the movement already made and takes nothing.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Movement recorded, Location points to it",
                    headers = @Header(name = "Location", description = "URL of the new movement, /api/transactions/{id}"),
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = TransactionResponse.class))),
            @ApiResponse(responseCode = "400", description = "Amount is missing, zero, negative or has more than two decimals",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the account",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "The account is frozen or closed",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "Insufficient funds: the problem carries the current balance. Or the Idempotency-Key was already used for another movement",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PostMapping("/accounts/{iban}/withdrawals")
    public ResponseEntity<TransactionResponse> withdraw(
            @Parameter(description = "IBAN of the account", example = "ES9121000418450200051332") @PathVariable String iban,
            @Parameter(description = IDEMPOTENCY_KEY) @RequestHeader(value = "Idempotency-Key", required = false) UUID idempotencyKey,
            @Valid @RequestBody MovementRequest request) {
        return created(once(iban, idempotencyKey, TransactionType.WITHDRAWAL, request,
                () -> transactionService.withdraw(iban, idempotencyKey, request)));
    }

    // Two requests with the same key at the same moment both miss the replay; the UNIQUE account and key then stop
    // the second insert, and it is answered with the movement that won, as transfers are. Without a key there is
    // no race to settle, so the error stays
    private TransactionResponse once(String iban, UUID idempotencyKey, TransactionType type, MovementRequest request,
                                     Supplier<TransactionResponse> movement) {
        try {
            return movement.get();
        } catch (DataIntegrityViolationException e) {
            if (idempotencyKey == null) {
                throw e;
            }
            return transactionService.replayAfterRace(iban, idempotencyKey, type, request).orElseThrow(() -> e);
        }
    }

    // GET /api/accounts/{iban}/transactions?page=0&size=20&type=DEPOSIT&description=rent, newest first by
    // default; the size is capped at 100 in application.properties. PagedModel is Spring Data's stable JSON
    // for a page ("content" and "page"), instead of serialising PageImpl directly
    @Operation(summary = "List the movements of an account",
            description = "One page of movements, newest first by default. The size is capped at 100. The owner or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "One page: the movements under content, the totals under page",
                    content = @Content(mediaType = JSON)),
            @ApiResponse(responseCode = "400", description = "Unknown sort field, or a type that does not exist",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is not the owner or an admin",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No account with that IBAN (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/accounts/{iban}/transactions")
    public PagedModel<TransactionResponse> history(
            @Parameter(description = "IBAN of the account", example = "ES9121000418450200051332") @PathVariable String iban,
            @Parameter(description = "Only movements of this type", example = "DEPOSIT")
            @RequestParam(required = false) TransactionType type,
            @Parameter(description = "Only movements whose description contains this text, any case", example = "rent")
            @RequestParam(required = false) String description,
            // @ParameterObject (springdoc): the Pageable is documented as its page, size and sort parameters
            @ParameterObject @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return new PagedModel<>(transactionService.history(iban, type, description, pageable));
    }

    // GET /api/accounts/{iban}/transactions/feed?cursor=<id>&limit=20: the feed for infinite scrolling.
    // @Min/@Max on the parameters: Spring MVC validates them itself and answers 400 when they fail
    @Operation(summary = "Feed of movements for infinite scrolling",
            description = "Newest first. Send the nextCursor of the last answer as cursor to get the older movements; nextCursor is null on the last page. The owner or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Movements and the cursor of the next page",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = TransactionFeed.class))),
            @ApiResponse(responseCode = "400", description = "limit is not between 1 and 100",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is not the owner or an admin",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No account with that IBAN (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/accounts/{iban}/transactions/feed")
    public TransactionFeed feed(
            @Parameter(description = "IBAN of the account", example = "ES9121000418450200051332") @PathVariable String iban,
            @Parameter(description = "Id of the last movement already received; omit it for the newest", example = "120")
            @RequestParam(required = false) Long cursor,
            @Parameter(description = "Movements to return, from 1 to 100", example = "20")
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return transactionService.feed(iban, cursor, limit);
    }

    @Operation(summary = "Get a movement by id",
            description = "One movement of the ledger. The owner of its account or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Movement found",
                    content = @Content(mediaType = JSON, schema = @Schema(implementation = TransactionResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The movement is not on an account of the caller (also for an id that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No movement with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/transactions/{id}")
    public TransactionResponse getById(
            @Parameter(description = "Id of the movement", example = "120") @PathVariable Long id) {
        return transactionService.getById(id);
    }

    // The movement lives at /api/transactions/{id}, not under the request URL: start from the context path
    private static ResponseEntity<TransactionResponse> created(TransactionResponse movement) {
        URI location = ServletUriComponentsBuilder
                .fromCurrentContextPath()
                .path("/api/transactions/{id}")
                .buildAndExpand(movement.id())
                .toUri();
        return ResponseEntity.created(location).body(movement);
    }
}
