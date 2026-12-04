package ghostek.ironvault.card;

import ghostek.ironvault.account.AccountAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

// The owner of a card is the owner of its account, and neither is in the URL, so @PreAuthorize asks this bean:
// "@cardAccess.isOwner(#id, authentication)"
@Component("cardAccess")
@RequiredArgsConstructor
public class CardAccess {

    private final CardRepository cardRepository;

    // One exists query that follows card -> account -> customer. An unknown card is simply not owned (403)
    public boolean isOwner(Long cardId, Authentication authentication) {
        Long customerId = AccountAccess.customerIdOf(authentication);
        if (customerId == null || cardId == null) {
            return false;
        }
        return cardRepository.existsByIdAndAccountCustomerId(cardId, customerId);
    }
}
