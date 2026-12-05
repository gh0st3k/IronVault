package ghostek.ironvault.transaction;

import ghostek.ironvault.transaction.dto.TransferRequest;
import ghostek.ironvault.transaction.dto.TransferResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/transfers")
@RequiredArgsConstructor
// @Tag groups the endpoints of the class under one heading in the API docs (course page 25)
@Tag(name = "Transfers", description = "Move money between two accounts, safe to retry")
public class TransferController {

    private static final String PROBLEM = "application/problem+json";

    private final TransferService transferService;

    @Operation(summary = "Get a transfer by id",
            description = "Either side of the transfer or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Transfer found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = TransferResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller owns neither account (also for an id that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No transfer with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/{id}")
    public TransferResponse getById(
            @Parameter(description = "Id of the transfer", example = "15") @PathVariable Long id) {
        return transferService.getById(id);
    }

    // @RequestHeader is required by default: no Idempotency-Key, or one that is not a UUID, is a 400 before the
    // service runs. The client makes one key per transfer it means and repeats it only when retrying
    @Operation(summary = "Make a transfer",
            description = "Moves money between two accounts of the same currency and writes a TRANSFER_OUT and a TRANSFER_IN movement. Only the owner of the source account may do it. The Idempotency-Key header makes it safe to retry: the same key with the same transfer answers the original transfer again and moves nothing.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Transfer made, or the original one for a repeated key. Location points to it",
                    headers = @Header(name = "Location", description = "URL of the transfer, /api/transfers/{id}"),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = TransferResponse.class))),
            @ApiResponse(responseCode = "400", description = "Missing or invalid Idempotency-Key, invalid amount, invalid destination IBAN, or both accounts are the same",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the source account (also for one that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "The destination account does not exist",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "An account is frozen or closed, the destination cannot receive money, the currencies differ, or another movement changed an account at the same time (try again)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "Insufficient funds (the problem carries the balance), or the key was already used for a different transfer",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PostMapping
    public ResponseEntity<TransferResponse> transfer(
            @Parameter(description = "One key per transfer the client means to make. Repeat it only to retry the same transfer",
                    example = "3f1c2a9e-5b7d-4c1e-9a52-0d6b8e4f7a10")
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        TransferResponse transfer;
        try {
            transfer = transferService.transfer(idempotencyKey, request);
        } catch (DataIntegrityViolationException e) {
            // Two requests with the same key at once: the second waits on the UNIQUE key and fails when the
            // first commits. It is a retry of the same transfer, so it gets that transfer back, not an error
            transfer = transferService.replayAfterRace(idempotencyKey, request).orElseThrow(() -> e);
        }
        // 201 Created + Location under the request URL: /api/transfers/{id}
        URI location = ServletUriComponentsBuilder
                .fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(transfer.id())
                .toUri();
        return ResponseEntity.created(location).body(transfer);
    }
}
