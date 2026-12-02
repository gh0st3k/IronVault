package ghostek.ironvault.auth;

import ghostek.ironvault.common.security.AdminAccount;
import ghostek.ironvault.customer.Customer;
import ghostek.ironvault.customer.CustomerService;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

// How Spring Security finds a user (course page 26): the AuthenticationManager calls loadUserByUsername with
// what the client typed and then checks the password against the hash. Customers log in with their email, but
// the name Spring keeps for them is the customer id, because the token's subject is the id (sub = customer id
// is the contract the other modules use in @PreAuthorize). The admin from configuration is looked up first, so a
// login still costs exactly one password check
@Service
public class LoginUserDetailsService implements UserDetailsService {

    private final CustomerService customerService;
    private final AdminAccount adminAccount;

    public LoginUserDetailsService(CustomerService customerService, AdminAccount adminAccount) {
        this.customerService = customerService;
        this.adminAccount = adminAccount;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        if (adminAccount.hasEmail(email)) {
            return User.builder()
                    .username(AdminAccount.USERNAME)
                    .password(adminAccount.passwordHash())
                    .roles("ADMIN")
                    .build();
        }

        Customer customer = customerService.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("No customer with that email"));

        return User.builder()
                .username(String.valueOf(customer.getId()))
                .password(customer.getPasswordHash())
                // .roles adds the ROLE_ prefix: the authority is ROLE_CUSTOMER
                .roles("CUSTOMER")
                // A closed customer cannot log in: Spring refuses a disabled user
                .disabled(customer.isClosed())
                .build();
    }
}
