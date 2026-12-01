package ghostek.ironvault.card;

import ghostek.ironvault.card.dto.cardLifeManagement.CardActivationRequest;
import ghostek.ironvault.card.dto.cardLifeManagement.CardActivationResponse;
import ghostek.ironvault.card.dto.cardLifeManagement.CardRenewResponse;
import ghostek.ironvault.card.dto.general.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/cards")
public class CardController {
    private final CardService cardService;

    public CardController(CardService cardService){
        this.cardService = cardService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CardCreateResponse registryCard(@RequestBody CardCreateRequest request){
        return cardService.registryCard(request);
    }

    @GetMapping
    public List<CardGetResponse> getCards(){
        return cardService.getCards();
    }

    //the card isn't physically deleted, it's status changes to CANCELED
    @DeleteMapping("/{id}")
    public CardDeleteResponse deleteCard(@PathVariable UUID id){
        return cardService.deleteCard(id);
    }

    @PatchMapping("/{id}")
    public CardUpdateResponse updateCard(@PathVariable UUID id, @RequestBody Map<String, Object> request){
        return cardService.updateCard(id, request);
    }

    //CARD LIFE MANAGEMENT

    /*@PostMapping("/{id}/activate")
    public CardActivationResponse activateCard(@PathVariable UUID id, @RequestBody CardActivationRequest request){
        return cardService.activateCard(id, request);
    }*/

    /*@PostMapping("/{id}/renew")
    public CardRenewResponse renewCard(@PathVariable UUID id){
        return cardService.renewCard(id);
    }*/
}