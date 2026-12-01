package ghostek.ironvault.card.dto.general;

import ghostek.ironvault.card.CardStatus;
import ghostek.ironvault.card.CardType;

import java.time.ZonedDateTime;
import java.util.UUID;

public record CardGetResponse(UUID id, String lastFourCard, ZonedDateTime expirationDate, CardStatus status, CardType type, ZonedDateTime createdAt) {
}
