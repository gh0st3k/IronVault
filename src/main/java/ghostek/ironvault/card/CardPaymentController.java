package ghostek.ironvault.card;

import ghostek.ironvault.card.dto.CardPaymentFeed;
import ghostek.ironvault.card.dto.CardPaymentRequest;
import ghostek.ironvault.card.dto.CardPaymentResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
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
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

// The payments of a card live under it: /api/cards/{id}/payments
@RestController
@RequestMapping("/api/cards/{id}/payments")
@RequiredArgsConstructor
@Tag(name = "Card payments", description = "Pay with a card, within its daily limit")
public class CardPaymentController {

    private static final String PROBLEM = "application/problem+json";

    private final CardPaymentService cardPaymentService;

    // POST /api/cards/{id}/payments: @Valid answers 400 with the field errors before the service runs. 201 with
    // the payment and a Location the client can read (course page 18)
    @Operation(summary = "Pay with a card",
            description = "Takes the amount from the card's account as a CARD_PAYMENT movement, with the merchant as its description. The card must be ACTIVE and not expired, and what it paid today plus this amount must not pass its daily limit. The owner only.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Paid. Location points to the payment",
                    headers = @Header(name = "Location", description = "URL of the payment, /api/cards/{id}/payments/{paymentId}"),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CardPaymentResponse.class),
                            examples = @ExampleObject(name = "payment", summary = "25.50 paid at a cafe", value = """
                                    {"id": 1, "cardId": 1, "amount": 25.50, "currency": "EUR", "merchant": "Cafe Central",
                                     "transactionId": 2, "createdAt": "2026-12-08T10:25:09Z"}"""))),
            @ApiResponse(responseCode = "400", description = "Amount missing, not positive or with more than two decimals, or merchant blank or too long",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(name = "missingAmount", summary = "No amount in the body", value = """
                                    {"title": "Invalid request", "status": 400, "detail": "Some fields are not valid",
                                     "instance": "/api/cards/1/payments", "errors": {"amount": "Amount is required"}}"""))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the card (an admin too, and any unknown id)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "The card is not ACTIVE or has expired, the daily limit would be passed, or the account is not active",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(name = "dailyLimitPassed", summary = "30.00 with 24.50 left of a limit of 50.00", value = """
                                    {"title": "Business rule violated", "status": 409,
                                     "detail": "Card 1 has 24.50 left of its daily limit of 50.00 today",
                                     "instance": "/api/cards/1/payments"}"""))),
            @ApiResponse(responseCode = "422", description = "Not enough money in the account; the problem says how much there is",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(name = "notEnoughMoney", summary = "500.00 from an account with 74.50", value = """
                                    {"title": "Insufficient funds", "status": 422,
                                     "detail": "Account ES8099990001450000000001 does not have enough money for this movement",
                                     "instance": "/api/cards/1/payments", "balance": 74.50}""")))
    })
    @PostMapping
    public ResponseEntity<CardPaymentResponse> pay(
            @Parameter(description = "Id of the card", example = "1") @PathVariable Long id,
            @Valid @RequestBody CardPaymentRequest request) {
        CardPaymentResponse payment = cardPaymentService.pay(id, request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{paymentId}")
                .buildAndExpand(payment.id())
                .toUri();
        return ResponseEntity.created(location).body(payment);
    }

    // GET /api/cards/{id}/payments: the collection a payment's URL sits in, as {content, page} (course page 13)
    @Operation(summary = "List the payments of a card",
            description = "Newest first, 20 per page by default; the sort parameter is ignored. An empty page when there is none. A cancelled or expired card keeps its list. The owner of the card or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "One page of payments",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PagedModel.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the card (also for a card that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No card with that id (admin)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping
    public PagedModel<CardPaymentResponse> list(
            @Parameter(description = "Id of the card", example = "1") @PathVariable Long id,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return new PagedModel<>(cardPaymentService.list(id, pageable));
    }

    // GET /api/cards/{id}/payments/feed?cursor=<id>&limit=20: the payments read with a cursor. @Min/@Max on the
    // parameter: Spring MVC validates it itself and answers 400 when it fails, as in the audit log's feed.
    // A literal path wins over the {paymentId} template, so "feed" is never read as a payment id
    @Operation(summary = "Read the payments of a card with a cursor",
            description = "Newest first. Send the nextCursor of the last answer as cursor to get the older payments; nextCursor is null on the last page. New payments never shift a page. The owner of the card or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Payments and the cursor of the next page",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CardPaymentFeed.class))),
            @ApiResponse(responseCode = "400", description = "limit is not between 1 and 100",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the card (also for a card that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No card with that id (admin)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/feed")
    public CardPaymentFeed feed(
            @Parameter(description = "Id of the card", example = "1") @PathVariable Long id,
            @Parameter(description = "Id of the last payment already received; omit it for the newest", example = "41")
            @RequestParam(required = false) Long cursor,
            @Parameter(description = "Payments to return, from 1 to 100", example = "20")
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return cardPaymentService.feed(id, cursor, limit);
    }

    // GET /api/cards/{id}/payments/{paymentId}: the URL the Location points to
    @Operation(summary = "Get a payment of a card",
            description = "The owner of the card or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Payment found",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CardPaymentResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the card (also for a card that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No such payment on this card",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/{paymentId}")
    public CardPaymentResponse getById(
            @Parameter(description = "Id of the card", example = "1") @PathVariable Long id,
            @Parameter(description = "Id of the payment", example = "7") @PathVariable Long paymentId) {
        return cardPaymentService.getById(id, paymentId);
    }
}
