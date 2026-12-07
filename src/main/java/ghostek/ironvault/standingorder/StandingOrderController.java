package ghostek.ironvault.standingorder;

import ghostek.ironvault.common.patch.JsonPatchOperation;
import ghostek.ironvault.standingorder.dto.StandingOrderRequest;
import ghostek.ironvault.standingorder.dto.StandingOrderResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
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
public class StandingOrderController {

    private final StandingOrderService standingOrderService;

    // POST /api/accounts/{iban}/standing-orders: @Valid answers 400 with the field errors before the service
    @PostMapping("/accounts/{iban}/standing-orders")
    public ResponseEntity<StandingOrderResponse> create(@PathVariable String iban,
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
    @GetMapping("/accounts/{iban}/standing-orders")
    public List<StandingOrderResponse> listByAccount(@PathVariable String iban) {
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
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "Not the owner of the order (also an admin, and any unknown id)",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "A test operation failed, or the order is cancelled",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "415", description = "Content-Type is not application/json-patch+json",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "The patch touches another path, gives a value of the wrong type, or leaves invalid data",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PatchMapping(path = "/standing-orders/{id}", consumes = "application/json-patch+json")
    public ResponseEntity<Void> patch(@Parameter(description = "Id of the standing order", example = "1") @PathVariable Long id,
                                      @RequestBody List<JsonPatchOperation> operations) {
        standingOrderService.patch(id, operations);
        return ResponseEntity.noContent().build();
    }

    // DELETE /api/standing-orders/{id}: 204, also when it was already cancelled (DELETE is idempotent)
    @DeleteMapping("/standing-orders/{id}")
    public ResponseEntity<Void> cancel(@PathVariable Long id) {
        standingOrderService.cancel(id);
        return ResponseEntity.noContent().build();
    }
}
