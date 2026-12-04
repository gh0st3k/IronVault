package ghostek.ironvault.card;

import ghostek.ironvault.card.dto.CardResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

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
}
