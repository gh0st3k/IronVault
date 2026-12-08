package ghostek.ironvault.card;

import ghostek.ironvault.card.dto.CardResponse;
import ghostek.ironvault.card.dto.CardV2Response;
import ghostek.ironvault.common.patch.JsonPatchOperation;
import ghostek.ironvault.card.dto.CardStatusRequest;
import ghostek.ironvault.card.dto.DailyLimitResponse;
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
import org.springframework.http.CacheControl;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
// "/api" only: cards are issued under their account but read by their own id, two different paths
@RequestMapping("/api")
@RequiredArgsConstructor
// @Tag groups the endpoints of the class under one heading in the API docs (course page 25)
@Tag(name = "Cards", description = "Issue debit cards and block, unblock or cancel them")
public class CardController {

    private static final String PROBLEM = "application/problem+json";

    private final CardService cardService;
    // What is left of the daily limit is worked out where the payments are, so the two never disagree
    private final CardPaymentService cardPaymentService;

    // POST /api/accounts/{iban}/cards: no body, the server decides number, expiry and limit
    @Operation(summary = "Issue a debit card",
            description = "No body: the bank chooses the number, the expiry (four years) and the daily limit. The answer shows only the last four digits. The owner of the account or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Card issued. Location points to it",
                    headers = @Header(name = "Location", description = "URL of the card, /api/cards/{id}"),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CardResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the account (also for an IBAN that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No account with that IBAN (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "The account is not active",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PostMapping("/accounts/{iban}/cards")
    public ResponseEntity<CardResponse> issue(
            @Parameter(description = "IBAN of the account", example = "ES8099990001450000000001") @PathVariable String iban) {
        CardResponse created = cardService.issue(iban);

        // 201 Created + Location. The card lives at /api/cards/{id}, not under the request URL,
        // so we start from the context path instead of fromCurrentRequest()
        URI location = ServletUriComponentsBuilder
                .fromCurrentContextPath()
                .path("/api/cards/{id}")
                .buildAndExpand(created.id())
                .toUri();

        return ResponseEntity
                .created(location)
                .body(created);
    }

    // GET /api/customers/{customerId}/cards: every card of the customer, as the accounts have their own list
    @Operation(summary = "List every card of a customer, version 1.0",
            description = "The cards of every account of the customer, in id order, cancelled ones too, each with its status and the IBAN of its account. The customer themselves or an admin. Two versions, chosen with the API-Version header: 1.0 (the default, deprecated) with the daily limit as a number, 2.0 with it as {amount, currency}.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The cards, [] when there are none",
                    content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = CardResponse.class)))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is another customer",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No customer with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping(path = "/customers/{customerId}/cards", version = "1.0")
    public List<CardResponse> listByCustomer(
            @Parameter(description = "Id of the customer", example = "1") @PathVariable Long customerId) {
        return cardService.listByCustomer(customerId);
    }

    // The same list in version 2.0 (course page 21). Same access rule, written once in the service
    @Operation(summary = "List every card of a customer, version 2.0",
            description = "Sent with API-Version: 2.0. The same list, with each daily limit as {amount, currency} in the currency of the card's account.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The cards, [] when there are none",
                    content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = CardV2Response.class)))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is another customer",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No customer with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping(path = "/customers/{customerId}/cards", version = "2.0")
    public List<CardV2Response> listByCustomerV2(
            @Parameter(description = "Id of the customer", example = "1") @PathVariable Long customerId) {
        return cardService.listByCustomerV2(customerId);
    }

    // GET /api/accounts/{iban}/cards: 200 with the list, [] when the account has none
    @Operation(summary = "List the cards of an account, version 1.0",
            description = "The owner of the account or an admin. Two versions, chosen with the API-Version header: 1.0 (the default, deprecated) with the daily limit as a number, 2.0 with it as {amount, currency}.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The cards, [] when there are none",
                    content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = CardResponse.class)))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the account (also for an IBAN that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No account with that IBAN (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping(path = "/accounts/{iban}/cards", version = "1.0")
    public List<CardResponse> listByAccount(
            @Parameter(description = "IBAN of the account", example = "ES8099990001450000000001") @PathVariable String iban) {
        return cardService.listByAccount(iban);
    }

    // The same list in version 2.0. Same access rule, written once in the service
    @Operation(summary = "List the cards of an account, version 2.0",
            description = "Sent with API-Version: 2.0. The same list, with each daily limit as {amount, currency} in the currency of the account.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The cards, [] when there are none",
                    content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = CardV2Response.class)))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the account (also for an IBAN that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No account with that IBAN (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping(path = "/accounts/{iban}/cards", version = "2.0")
    public List<CardV2Response> listByAccountV2(
            @Parameter(description = "IBAN of the account", example = "ES8099990001450000000001") @PathVariable String iban) {
        return cardService.listByAccountV2(iban);
    }

    // GET /api/cards?status=BLOCKED&type=DEBIT&page=0&size=20: the filters are optional and go in the query.
    // Spring turns the text into the enums, so an unknown value is 400 before this runs. PagedModel puts the cards
    // under "content" and the totals under "page" (course page 13)
    @Operation(summary = "Search the cards of the bank",
            description = "Optional filters by status and type, combined with and; none gives every card. By id, 20 per page by default. Numbers masked as everywhere. Admin only.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "One page of cards",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PagedModel.class))),
            @ApiResponse(responseCode = "400", description = "A status or type that does not exist",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is not an admin",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/cards")
    public PagedModel<CardResponse> search(
            @Parameter(description = "Only cards in this status", example = "BLOCKED") @RequestParam(required = false) CardStatus status,
            @Parameter(description = "Only cards of this type", example = "DEBIT") @RequestParam(required = false) CardType type,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return new PagedModel<>(cardService.search(status, type, pageable));
    }

    // GET /api/cards/{id}: 200 with the card and its ETag, 304 when If-None-Match is that ETag, or 404 as ProblemDetail
    @Operation(summary = "Get a card by id, version 1.0",
            description = "The owner of its account or an admin. The answer carries the card's version as an ETag; sent back in If-None-Match, the answer is 304 with no body while the card has not changed. Two versions, chosen with the API-Version header: 1.0 (the default, deprecated) with the daily limit as a number, 2.0 with it as {amount, currency}.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Card found. ETag is its version, to send back in If-None-Match",
                    headers = @Header(name = "ETag", description = "Version of the card, for example \"3\""),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CardResponse.class))),
            @ApiResponse(responseCode = "304", description = "The card has not changed since that ETag", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the card (also for an id that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No card with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping(path = "/cards/{id}", version = "1.0")
    public ResponseEntity<CardResponse> getById(
            @Parameter(description = "Id of the card", example = "1") @PathVariable Long id) {
        VersionedCard<CardResponse> card = cardService.getById(id);
        return withETag(card, String.valueOf(card.version()));
    }

    // The same card in version 2.0, with the same Cache-Control, so 304 works as in 1.0. Its ETag ends in -v2: the
    // body differs, so an ETag of the 1.0 answer must not earn a 304 here
    @Operation(summary = "Get a card by id, version 2.0",
            description = "Sent with API-Version: 2.0. The same card, with the daily limit as {amount, currency} in the currency of its account. Its ETag ends in -v2, and 304 with it in If-None-Match.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Card found. ETag is its version, to send back in If-None-Match",
                    headers = @Header(name = "ETag", description = "Version of the card, for example \"3-v2\""),
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CardV2Response.class))),
            @ApiResponse(responseCode = "304", description = "The card has not changed since that ETag", content = @Content),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the card (also for an id that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No card with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping(path = "/cards/{id}", version = "2.0")
    public ResponseEntity<CardV2Response> getByIdV2(
            @Parameter(description = "Id of the card", example = "1") @PathVariable Long id) {
        VersionedCard<CardV2Response> card = cardService.getByIdV2(id);
        return withETag(card, card.version() + "-v2");
    }

    // HTTP caching, the explicit way of course page 22: the ETag is the card's version. When the request's
    // If-None-Match is the same, Spring answers 304 with no body by itself. private + no-cache, not the
    // course's public max-age: a browser may keep the bank data of one customer but must ask before using it,
    // and no shared cache keeps it. Vary: API-Version tells that cache the header picks the body, so it never
    // hands one version's answer to a request for the other
    private static <T> ResponseEntity<T> withETag(VersionedCard<T> card, String eTag) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noCache().cachePrivate())
                .eTag(eTag)
                .varyBy("API-Version")
                .body(card.card());
    }

    // PUT /api/cards/{id}/status: 200 with the card. @Valid answers 400 if status is missing, and Jackson
    // answers 400 for a value that is not a CardStatus. A change the rules forbid is a 409
    // The request body is described in @Operation with the swagger @RequestBody, written in full because Spring's
    // @RequestBody on the parameter has the same name. @ExampleObject puts a whole example body in the docs
    @Operation(summary = "Change a card's status",
            description = "ACTIVE and BLOCKED go back and forth, CANCELLED is final. The same status again changes nothing. The owner of its account or an admin.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                    mediaType = "application/json", schema = @Schema(implementation = CardStatusRequest.class),
                    examples = @ExampleObject(name = "block", summary = "Block the card", value = """
                            {"status": "BLOCKED"}"""))))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The card with its new status",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = CardResponse.class))),
            @ApiResponse(responseCode = "400", description = "Missing or unknown status",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the card (also for an id that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No card with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "The card is cancelled",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(name = "cancelledCard", summary = "ACTIVE asked for a cancelled card", value = """
                                    {"title": "Business rule violated", "status": 409,
                                     "detail": "Card 1 is cancelled and cannot change its status",
                                     "instance": "/api/cards/1/status"}""")))
    })
    @PutMapping("/cards/{id}/status")
    public CardResponse changeStatus(
            @Parameter(description = "Id of the card", example = "1") @PathVariable Long id, @Valid @RequestBody CardStatusRequest request) {
        return cardService.changeStatus(id, request.status());
    }

    // PATCH /api/cards/{id} with Content-Type application/json-patch+json, the media type of RFC 6902; consumes makes
    // any other type a 415. 204 with no body, as the other PATCH of the API
    @Operation(summary = "Change a card's daily limit",
            description = "JSON Patch (RFC 6902) on /dailyLimit only, from 1.00 to 5000.00. The status has its own endpoint. The owner of its account or an admin.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                    mediaType = "application/json-patch+json",
                    examples = @ExampleObject(name = "newLimit", summary = "Check the limit, then set it to 600.00", value = """
                            [{"op": "test", "path": "/dailyLimit", "value": 1000.00},
                             {"op": "replace", "path": "/dailyLimit", "value": 600.00}]"""))))
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "Patch applied, no body"),
            @ApiResponse(responseCode = "400", description = "Unreadable JSON, or an operation without op, path or value",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the card (also for an id that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No card with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "409", description = "A test operation failed, or the card is cancelled",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "415", description = "Content-Type is not application/json-patch+json",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "422", description = "The patch touches another path, gives a value of the wrong type, or leaves an invalid limit",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class),
                            examples = @ExampleObject(name = "anotherPath", summary = "A patch on /status", value = """
                                    {"title": "Invalid patch", "status": 422,
                                     "detail": "The patch touches data that cannot be changed",
                                     "instance": "/api/cards/1", "errors": {"/status": "Only /dailyLimit can be patched"}}""")))
    })
    @PatchMapping(path = "/cards/{id}", consumes = "application/json-patch+json")
    public ResponseEntity<Void> patch(@Parameter(description = "Id of the card", example = "1") @PathVariable Long id,
                                      @RequestBody List<JsonPatchOperation> operations) {
        cardService.patch(id, operations);
        return ResponseEntity.noContent().build();
    }

    // GET /api/cards/{id}/daily-limit: what the card can still pay today, without trying a payment that fails
    @Operation(summary = "Get what a card can still pay today",
            description = "The daily limit, what the card paid since the start of today in UTC, and what is left (0.00 when the limit was lowered under what was paid). The same numbers a payment checks. Any status answers. The owner of its account or an admin.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "The limit, what was paid today and what is left",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = DailyLimitResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller does not own the card (also for an id that does not exist)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "404", description = "No card with that id (admin only sees this)",
                    content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/cards/{id}/daily-limit")
    public DailyLimitResponse dailyLimit(@Parameter(description = "Id of the card", example = "5") @PathVariable Long id) {
        return cardPaymentService.getDailyLimit(id);
    }
}
