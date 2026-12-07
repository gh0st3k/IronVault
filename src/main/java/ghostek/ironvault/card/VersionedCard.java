package ghostek.ironvault.card;

import ghostek.ironvault.card.dto.CardResponse;

// A card with its version, for the ETag. The version stays out of CardResponse, whose JSON the web app reads
public record VersionedCard(CardResponse card, Long version) {
}
