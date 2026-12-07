package ghostek.ironvault.card.dto;

import ghostek.ironvault.card.CardStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

// The whole new state of the card's status, so PUT: sending it twice leaves the same result
@Schema(description = "The status the card moves to")
public record CardStatusRequest(
        @Schema(description = "ACTIVE and BLOCKED go back and forth; CANCELLED is final", example = "BLOCKED")
        @NotNull CardStatus status) {
}
