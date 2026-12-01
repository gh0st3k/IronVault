package ghostek.ironvault.card.dto.general;

import ghostek.ironvault.card.CardStatus;
import ghostek.ironvault.card.CardType;

import java.time.ZonedDateTime;
import java.util.UUID;

public record CardCreateResponse(UUID id, String lastFourCard, int token, ZonedDateTime expirationDate, CardStatus status, CardType type, ZonedDateTime createdAt) {
}
