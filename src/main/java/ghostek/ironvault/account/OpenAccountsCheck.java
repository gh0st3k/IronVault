package ghostek.ironvault.account;

import ghostek.ironvault.customer.CustomerAccounts;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// The account side of CustomerAccounts: CustomerService gets this bean through the interface and never
// sees the account repository
@Component
@RequiredArgsConstructor
class OpenAccountsCheck implements CustomerAccounts {

    private final AccountRepository accountRepository;

    @Override
    public boolean hasOpenAccounts(Long customerId) {
        return accountRepository.existsByCustomerIdAndStatusNot(customerId, AccountStatus.CLOSED);
    }
}
