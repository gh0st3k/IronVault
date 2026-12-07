package ghostek.ironvault.card.dto;

import ghostek.ironvault.account.AccountCurrency;
import ghostek.ironvault.card.CardPayment;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

// The card number goes nowhere: a payment is told by its card's id
@Schema(description = "A payment made with a card")
public record CardPaymentResponse(
        @Schema(description = "Id of the payment", example = "7")
        Long id,
        @Schema(description = "Id of the card that paid", example = "1")
        Long cardId,
        @Schema(description = "Amount paid", example = "25.50")
        BigDecimal amount,
        @Schema(description = "Currency of the card's account", example = "EUR")
        AccountCurrency currency,
        @Schema(description = "Where the card paid", example = "Cafe Central")
        String merchant,
        @Schema(description = "Id of the CARD_PAYMENT movement in the account's history", example = "42")
        Long transactionId,
        @Schema(description = "When it was paid, in UTC", example = "2026-12-08T09:30:00Z")
        OffsetDateTime createdAt
) {

    // Reads the card's LAZY account, so it runs inside a transaction
    public static CardPaymentResponse from(CardPayment payment) {
        return new CardPaymentResponse(payment.getId(), payment.getCard().getId(), payment.getAmount(),
                payment.getCard().getAccount().getCurrency(), payment.getMerchant(), payment.getTransactionId(),
                payment.getCreatedAt());
    }
}
