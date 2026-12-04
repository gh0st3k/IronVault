package ghostek.ironvault.account;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

// The owner of an IBAN is not in the URL, so @PreAuthorize asks this bean by its name:
// "@accountAccess.isOwner(#iban, authentication)"
@Component("accountAccess")
@RequiredArgsConstructor
public class AccountAccess {

    private final AccountRepository accountRepository;

    // The name of the authentication is the token's sub, the customer id. One exists query, no entity loaded.
    // An unknown IBAN is simply not owned: the caller gets 403, so the answer does not tell which IBANs exist
    public boolean isOwner(String iban, Authentication authentication) {
        Long customerId = customerIdOf(authentication);
        if (customerId == null || iban == null) {
            return false;
        }
        return accountRepository.existsByIbanAndCustomerId(Iban.normalize(iban), customerId);
    }

    // The admin's sub is "admin", not a number: an admin never owns an account. Public for CardAccess
    public static Long customerIdOf(Authentication authentication) {
        try {
            return Long.valueOf(authentication.getName());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
