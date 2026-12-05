package ghostek.ironvault.transaction;

import ghostek.ironvault.account.AccountAccess;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

// The rule for reading a transfer, used from @PreAuthorize as @transferAccess: the caller owns one of its two
// accounts. One query; an unknown id is simply not theirs, so the answer is 403 and ids cannot be probed
@Component("transferAccess")
@RequiredArgsConstructor
public class TransferAccess {

    private final TransferRepository transferRepository;

    public boolean isParty(Long transferId, Authentication authentication) {
        Long customerId = AccountAccess.customerIdOf(authentication);
        if (customerId == null || transferId == null) {
            return false;
        }
        return transferRepository.isParty(transferId, customerId);
    }
}
