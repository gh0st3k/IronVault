package ghostek.ironvault.card.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import ghostek.ironvault.card.Card;
import ghostek.ironvault.card.CardNumbers;
import ghostek.ironvault.card.CardStatus;
import ghostek.ironvault.card.CardType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.YearMonth;

// Never the full number and never a CVV: the client gets the last four digits and the expiry, as printed
// on a statement
@Schema(description = "A card. The full number never leaves the server")
public record CardResponse(
        @Schema(description = "Id of the card", example = "1")
        Long id,
        @Schema(description = "Only the last four digits are shown", example = "**** **** **** 5678")
        String maskedNumber,
        // @JsonFormat: written as "12/30", the way it is printed on the card, instead of "2030-12"
        @Schema(description = "Month it expires, as printed on the card", example = "12/30")
        @JsonFormat(pattern = "MM/yy") YearMonth expiry,
        @Schema(description = "Kind of card", example = "DEBIT")
        CardType type,
        @Schema(description = "ACTIVE, BLOCKED or CANCELLED", example = "ACTIVE")
        CardStatus status,
        @Schema(description = "Most it can spend in a day, two decimals", example = "600.00")
        BigDecimal dailyLimit,
        @Schema(description = "IBAN of the account it pays from", example = "ES8099990001450000000001")
        String accountIban
) {
    // Reads the account's IBAN, so it must run inside the service's transaction (the account is LAZY)
    public static CardResponse from(Card card) {
        return new CardResponse(
                card.getId(),
                CardNumbers.mask(card.getNumber()),
                YearMonth.from(card.getExpiryDate()),
                card.getType(),
                card.getStatus(),
                card.getDailyLimit(),
                card.getAccount().getIban());
    }
}
