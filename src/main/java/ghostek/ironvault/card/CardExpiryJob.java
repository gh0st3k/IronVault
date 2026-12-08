package ghostek.ironvault.card;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// The bank stops a card once it has expired (course page 20): the second nightly job, after the ledger check at
// 03:00 (the standing orders run every minute, not at night)
@Slf4j
@Component
@RequiredArgsConstructor
public class CardExpiryJob {

    private final CardService cardService;

    // @Scheduled with a cron from the properties: every night at 03:30. The tests turn it off with "-" and call
    // this method themselves
    @Scheduled(cron = "${app.card-expiry.cron}")
    public void cancelExpiredCards() {
        int cancelled = cardService.cancelExpiredCards();
        log.info("Card expiry: {} expired card(s) cancelled", cancelled);
    }
}
