package ghostek.ironvault.card;

import ghostek.ironvault.card.dto.CardResponse;
import ghostek.ironvault.card.dto.CardStatusRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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
