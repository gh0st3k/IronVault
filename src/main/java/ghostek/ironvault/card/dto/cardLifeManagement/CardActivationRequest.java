package ghostek.ironvault.card.dto.cardLifeManagement;

import ghostek.ironvault.card.CardStatus;
import ghostek.ironvault.card.CardType;

import java.time.ZonedDateTime;
import java.util.UUID;

public record CardActivationRequest(UUID id, String lastFourCard, int token, ZonedDateTime expirationDate, CardStatus status, CardType type, ZonedDateTime createdAt) {
}
