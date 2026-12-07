package ghostek.ironvault.card;

import ghostek.ironvault.card.dto.CardResponse;
import ghostek.ironvault.card.dto.CardStatusRequest;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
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
public class CardController {

    private final CardService cardService;

    // POST /api/accounts/{iban}/cards: no body, the server decides number, expiry and limit
    @PostMapping("/accounts/{iban}/cards")
    public ResponseEntity<CardResponse> issue(@PathVariable String iban) {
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

    // GET /api/accounts/{iban}/cards: 200 with the list, [] when the account has none
    @GetMapping("/accounts/{iban}/cards")
    public List<CardResponse> listByAccount(@PathVariable String iban) {
        return cardService.listByAccount(iban);
    }

    // GET /api/cards/{id}: 200 with the card, or 404 as ProblemDetail
    // GET /api/cards?status=BLOCKED&type=DEBIT&page=0&size=20: the filters are optional and go in the query.
    // Spring turns the text into the enums, so an unknown value is 400 before this runs. PagedModel puts the cards
    // under "content" and the totals under "page" (course page 13)
    @Operation(summary = "Search the cards of the bank",
            description = "Optional filters by status and type, combined with and; none gives every card. By id, 20 per page by default. Numbers masked as everywhere. Admin only.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "One page of cards",
                    content = @Content(mediaType = "application/json", schema = @Schema(implementation = PagedModel.class))),
            @ApiResponse(responseCode = "400", description = "A status or type that does not exist",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "401", description = "Missing, expired or invalid access token",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
            @ApiResponse(responseCode = "403", description = "The caller is not an admin",
                    content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/cards")
    public PagedModel<CardResponse> search(
            @Parameter(description = "Only cards in this status", example = "BLOCKED") @RequestParam(required = false) CardStatus status,
            @Parameter(description = "Only cards of this type", example = "DEBIT") @RequestParam(required = false) CardType type,
            @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return new PagedModel<>(cardService.search(status, type, pageable));
    }

    @GetMapping("/cards/{id}")
    public CardResponse getById(@PathVariable Long id) {
        return cardService.getById(id);
    }

    // PUT /api/cards/{id}/status: 200 with the card. @Valid answers 400 if status is missing, and Jackson
    // answers 400 for a value that is not a CardStatus. A change the rules forbid is a 409
    @PutMapping("/cards/{id}/status")
    public CardResponse changeStatus(@PathVariable Long id, @Valid @RequestBody CardStatusRequest request) {
        return cardService.changeStatus(id, request.status());
    }
}
