package ghostek.ironvault.card.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import ghostek.ironvault.account.dto.Money;
import ghostek.ironvault.card.Card;
import ghostek.ironvault.card.CardNumbers;
import ghostek.ironvault.card.CardStatus;
import ghostek.ironvault.card.CardType;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.YearMonth;

// Version 2.0 of a card: the same fields as CardResponse, with the daily limit as {amount, currency} in the
// currency of the card's account, as every amount in 2.0. Still never the full number and never a CVV
@Schema(description = "A card, version 2.0. The full number never leaves the server")
public record CardV2Response(
        @Schema(description = "Id of the card", example = "1")
        Long id,
        @Schema(description = "Only the last four digits are shown", example = "**** **** **** 5678")
        String maskedNumber,
        @Schema(description = "Month it expires, as printed on the card", example = "12/30")
        @JsonFormat(pattern = "MM/yy") YearMonth expiry,
        @Schema(description = "Kind of card", example = "DEBIT")
        CardType type,
        @Schema(description = "ACTIVE, BLOCKED or CANCELLED", example = "ACTIVE")
        CardStatus status,
        @Schema(description = "Most it can spend in a day, in the currency of its account")
        Money dailyLimit,
        @Schema(description = "IBAN of the account it pays from", example = "ES8099990001450000000001")
        String accountIban
) {
    // Reads the LAZY account (its IBAN and currency), so it runs inside the service's transaction
    public static CardV2Response from(Card card) {
        return new CardV2Response(
                card.getId(),
                CardNumbers.mask(card.getNumber()),
                YearMonth.from(card.getExpiryDate()),
                card.getType(),
                card.getStatus(),
                new Money(card.getDailyLimit(), card.getAccount().getCurrency()),
                card.getAccount().getIban());
    }
}
