package ghostek.ironvault.standingorder;

import ghostek.ironvault.common.patch.JsonPatchOperation;
import ghostek.ironvault.standingorder.dto.StandingOrderRequest;
import ghostek.ironvault.standingorder.dto.StandingOrderResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;

// @RestController = @Controller + @ResponseBody: what each method returns is written as JSON
@RestController
// "/api" only: orders are created under their account but reached by their own id, two different paths
@RequestMapping("/api")
@RequiredArgsConstructor
// @Tag groups the endpoints of the class under one heading in the API docs (course page 25)
@Tag(name = "Standing orders", description = "Monthly payments from an account, paid on their day by a job")
public class StandingOrderController {

    private static final String PROBLEM = "application/problem+json";

    private final StandingOrderService standingOrderService;

    // POST /api/accounts/{iban}/standing-orders: @Valid answers 400 with the field errors before the service
    @Operation(summary = "Set up a standing order",
            description = "A payment of the same amount to the same IBAN every month, on dayOfMonth (1 to 28, so every month has it). nextRunOn is today when the day matches. The owner only: an admin gets 403.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Created; Location points to /api/standing-orders/{id}",
                    headers = @Header(name = "Location", description = "URL of the new standing order"),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = StandingOrderResponse.class))),
            @ApiResponse(responseCode = "400", description = "Invalid field, invalid destination IBAN, or the same account as destination",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The account is not the caller's",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No account with the destination IBAN",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "The account is closed, the destination cannot receive money (closed or frozen), or it is in another currency",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PostMapping("/accounts/{iban}/standing-orders")
    public ResponseEntity<StandingOrderResponse> create(
            @Parameter(description = "IBAN of the account that pays", example = "ES8099990001450000000001")
            @PathVariable String iban,
                                                        @Valid @RequestBody StandingOrderRequest request) {
        StandingOrderResponse created = standingOrderService.create(iban, request);

        // 201 Created + Location. The order lives at /api/standing-orders/{id}, not under the request URL
        URI location = ServletUriComponentsBuilder
                .fromCurrentContextPath()
                .path("/api/standing-orders/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    // GET /api/accounts/{iban}/standing-orders: 200 with the active orders, [] when there are none
    @Operation(summary = "List the active standing orders of an account",
            description = "Oldest first, each with its next and last run; [] when there is none. The owner or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The active orders",
                    content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = StandingOrderResponse.class)))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The account is not the caller's",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No account with that IBAN (admin)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/accounts/{iban}/standing-orders")
    public List<StandingOrderResponse> listByAccount(
            @Parameter(description = "IBAN of the account", example = "ES8099990001450000000001")
            @PathVariable String iban) {
        return standingOrderService.listByAccount(iban);
    }

    // PATCH /api/standing-orders/{id} with a JSON Patch, e.g. [{"op": "replace", "path": "/amount", "value": 20.00}].
    // consumes: any other Content-Type is 415. Only the amount and the description (see the service).
    // 204 with no body, as the customer's PATCH: the list of the account shows the result
    @Operation(summary = "Change the amount or the description of a standing order",
            description = "JSON Patch (RFC 6902) on /amount and /description only. The next payment sends the new amount; the day and the destination stay. The owner of its account only.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Patch applied, no body"),
            @ApiResponse(responseCode = "400", description = "Unreadable JSON, or an operation without op, path or value",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "Not the owner of the order (also an admin, and any unknown id)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "A test operation failed, or the order is cancelled",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "415", description = "Content-Type is not application/json-patch+json",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "The patch touches another path, gives a value of the wrong type, or leaves invalid data",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PatchMapping(path = "/standing-orders/{id}", consumes = "application/json-patch+json")
    public ResponseEntity<Void> patch(@Parameter(description = "Id of the standing order", example = "1") @PathVariable Long id,
                                      @RequestBody List<JsonPatchOperation> operations) {
        standingOrderService.patch(id, operations);
        return ResponseEntity.noContent().build();
    }

    // GET /api/standing-orders/{id}: 200 with the order, the URL the Location of POST points to
    @Operation(summary = "Get a standing order by id",
            description = "The URL the Location of its creation points to. A cancelled order is read too, with cancelledAt. The owner of its account or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Standing order found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = StandingOrderResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The order is not the caller's (also for an id that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No standing order with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/standing-orders/{id}")
    public StandingOrderResponse getById(@Parameter(description = "Id of the standing order", example = "1")
                                         @PathVariable Long id) {
        return standingOrderService.getById(id);
    }

    // DELETE /api/standing-orders/{id}: 204, also when it was already cancelled (DELETE is idempotent)
    @Operation(summary = "Cancel a standing order",
            description = "The order stays as a record with cancelledAt and is never paid again. Cancelling it twice is 204 too. The owner of its account or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Cancelled, or it already was"),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The order is not the caller's",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No standing order with that id (admin)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @DeleteMapping("/standing-orders/{id}")
    public ResponseEntity<Void> cancel(@Parameter(description = "Id of the standing order", example = "1")
                                       @PathVariable Long id) {
        standingOrderService.cancel(id);
        return ResponseEntity.noContent().build();
    }
}
