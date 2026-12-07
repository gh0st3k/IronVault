package ghostek.ironvault.card.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

// The shape of a cursor page in the course: the payments and the cursor that asks for the older ones
@Schema(description = "A page of a card's payments read with a cursor")
public record CardPaymentFeed(
        @Schema(description = "Payments, newest first")
        List<CardPaymentResponse> data,
        @Schema(description = "Send it as cursor to get the next page, null when there is nothing older", example = "41")
        Long nextCursor) {
}
