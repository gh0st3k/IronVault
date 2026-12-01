package ghostek.ironvault.card;

import ghostek.ironvault.card.dto.cardLifeManagement.CardActivationRequest;
import ghostek.ironvault.card.dto.cardLifeManagement.CardActivationResponse;
import ghostek.ironvault.card.dto.general.*;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class CardService {
    private final CardRepository cardRepository;

    public CardService(CardRepository cardRepository){
        this.cardRepository = cardRepository;
    }


    //////////////////////////////////
    /////////GENERAL FUNCTIONS////////
    //////////////////////////////////

    //CREATE CARD

    public CardCreateResponse registryCard(CardCreateRequest request){
        Card card = createCard(request);

        cardRepository.save(card);
        return toCreateResponse(card);
    }

    private Card createCard(CardCreateRequest request){
        Card card = new Card();
        card.setId(request.id());
        card.setLastFourCard(request.lastFourCard());
        card.setToken(request.token());
        card.setExpirationDate(request.expirationDate());
        //the cvv won't be set until the own customer requests it
        card.setStatus(request.status()); //the status of the created card will be set to INACTIVE, the user himself will have to activate it
        card.setType(request.type());
        card.setCreatedAt(request.createdAt());

        return card;
    }

    private CardCreateResponse toCreateResponse(Card card){
        return new CardCreateResponse(card.getId(), card.getLastFourCard(), card.getToken(), card.getExpirationDate(), card.getStatus(), card.getType(), card.getCreatedAt());
    }

    //GET CARDS FUNCTION

    public List<CardGetResponse> getCards(){
        return cardRepository.findAll().stream().map(this::toGetResponse).toList();
    }

    private CardGetResponse toGetResponse(Card card){
        return new CardGetResponse(card.getId(), card.getLastFourCard(), card.getExpirationDate(), card.getStatus(), card.getType(), card.getCreatedAt());
    }

    //DELETE CARD FUNCTION

    public CardDeleteResponse deleteCard(UUID id){
        Card card = cardRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("No se ha podido eliminar la tarjeta: " + id));

        card.setStatus(CardStatus.INACTIVE); //card status changes to INACTIVE, the information won't be deleted so the bank can keep a record of all cards
        cardRepository.save(card);
        return toDeleteResponse(card);
    }

    private CardDeleteResponse toDeleteResponse(Card card){
        return new CardDeleteResponse(card.getId(), card.getLastFourCard(), card.getToken(), card.getExpirationDate(), card.getStatus(), card.getType(), card.getCreatedAt());
    }

    //UPDATE CARD

    public CardUpdateResponse updateCard(UUID id, Map<String, Object> request){
        Card card = cardRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("No se ha podido modificar la tarjeta: " + id));

        if(request.containsValue("status")){
            card.setStatus((CardStatus) request.get("status"));
        }else if(request.containsValue("type")){
            card.setType((CardType) request.get("type"));
        }

        cardRepository.save(card);
        return toUpdateResponse(card);
    }

    private CardUpdateResponse toUpdateResponse(Card card){
        return new CardUpdateResponse(card.getId(), card.getLastFourCard(), card.getToken(), card.getExpirationDate(), card.getStatus(), card.getType(), card.getCreatedAt());
    }

    //////////////////////////////////
    ///////CARD LIFE MANAGEMENT///////
    //////////////////////////////////

    //ACTIVATION

    public CardActivationResponse activateCard(CardActivationRequest request){
        if(request == null || request.lastFourCard() == null){
            throw new IllegalArgumentException("Los últimos cuatro dígitos de la tarjeta son obligatorios");
        }

        Card card = findCardForUpdate;
    }

    //RENOVATION

    //REISSUANCE DUE TO EXPIRATION

    //REISSUANCE DUE TO LOSS/ROBBERY

    //CANCELATION

    //TEMPORARY BLOCK

    //UNLOCK
}