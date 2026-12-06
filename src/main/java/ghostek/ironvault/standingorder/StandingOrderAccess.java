package ghostek.ironvault.standingorder;

import ghostek.ironvault.account.AccountAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

// The owner of an order is the owner of its source account, and neither is in the URL, so @PreAuthorize asks
// this bean: "@standingOrderAccess.isOwner(#id, authentication)"
@Component("standingOrderAccess")
@RequiredArgsConstructor
public class StandingOrderAccess {

    private final StandingOrderRepository standingOrderRepository;

    // One exists query that follows order -> account -> customer. An unknown order is simply not owned (403)
    public boolean isOwner(Long orderId, Authentication authentication) {
        Long customerId = AccountAccess.customerIdOf(authentication);
        if (customerId == null || orderId == null) {
            return false;
        }
        return standingOrderRepository.existsByIdAndAccountCustomerId(orderId, customerId);
    }
}
