package ghostek.ironvault.customer;

import ghostek.ironvault.customer.dto.CustomerRequest;
import ghostek.ironvault.customer.dto.CustomerResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Registration through the API: the customer and their welcome credit in one database transaction. It is a
// service of its own because CustomerService cannot depend on WelcomeCredit: the account service already
// depends on CustomerService, and two beans cannot need each other through their constructors
@Service
@RequiredArgsConstructor
public class CustomerRegistration {

    private final CustomerService customerService;
    private final WelcomeCredit welcomeCredit;

    // If the credit fails, the registration is rolled back with it
    @Transactional
    public CustomerResponse register(CustomerRequest request) {
        CustomerResponse created = customerService.registerCustomer(request);
        welcomeCredit.grant(created.id());
        return created;
    }
}
