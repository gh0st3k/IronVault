package ghostek.ironvault.card.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import ghostek.ironvault.card.Card;
import ghostek.ironvault.card.CardNumbers;
import ghostek.ironvault.card.CardStatus;
import ghostek.ironvault.card.CardType;

import java.math.BigDecimal;
import java.time.YearMonth;

// Never the full number and never a CVV: the client gets the last four digits and the expiry, as printed
// on a statement
public record CardResponse(
        Long id,
        String maskedNumber,
        // @JsonFormat: written as "12/30", the way it is printed on the card, instead of "2030-12"
        @JsonFormat(pattern = "MM/yy") YearMonth expiry,
        CardType type,
        CardStatus status,
        BigDecimal dailyLimit,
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
