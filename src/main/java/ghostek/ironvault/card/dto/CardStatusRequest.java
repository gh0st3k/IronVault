package ghostek.ironvault.card.dto;

import ghostek.ironvault.card.CardStatus;
import jakarta.validation.constraints.NotNull;

// The whole new state of the card's status, so PUT: sending it twice leaves the same result
public record CardStatusRequest(@NotNull CardStatus status) {
}
