package ghostek.ironvault.card.dto;

import ghostek.ironvault.account.AccountCurrency;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;

// What a card can still pay today: the same numbers the payment checks
@Schema(description = "What a card has paid today and what is left of its daily limit")
public record DailyLimitResponse(
        @Schema(description = "Id of the card", example = "5")
        Long cardId,
        @Schema(description = "Daily limit of the card", example = "600.00")
        BigDecimal dailyLimit,
        @Schema(description = "What the card paid since the start of today in UTC", example = "25.50")
        BigDecimal paidToday,
        @Schema(description = "What it can still pay today; 0.00 when the limit was lowered under what was paid", example = "574.50")
        BigDecimal left,
        @Schema(description = "Currency of the card's account", example = "EUR")
        AccountCurrency currency,
        @Schema(description = "The day these numbers are for, in UTC", example = "2026-12-08")
        LocalDate day
) {
}
