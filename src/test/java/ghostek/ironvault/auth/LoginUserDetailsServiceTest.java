package ghostek.ironvault.auth;

import ghostek.ironvault.common.security.AdminAccount;
import ghostek.ironvault.customer.Customer;
import ghostek.ironvault.customer.CustomerService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.time.OffsetDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoginUserDetailsServiceTest {

    @Mock
    private CustomerService customerService;

    // A mock answers false to hasEmail unless a test says otherwise: by default every email is a customer's
    @Mock
    private AdminAccount adminAccount;

    @InjectMocks
    private LoginUserDetailsService userDetailsService;

    // Logged in by email, known to Spring by id: the id is what the token carries as its subject
    @Test
    void loadUserByUsername_activeCustomer_isAnEnabledCustomerNamedByItsId() {
        when(customerService.findByEmail("ana@example.com")).thenReturn(Optional.of(customer(null)));

        UserDetails user = userDetailsService.loadUserByUsername("ana@example.com");

        assertEquals("7", user.getUsername());
        assertEquals("$argon2id$fake", user.getPassword());
        assertEquals(AuthorityUtils.createAuthorityList("ROLE_CUSTOMER"), user.getAuthorities().stream().toList());
        assertTrue(user.isEnabled());
    }

    // The admin is found by its configured email and known to Spring as "admin", without asking the customers
    @Test
    void loadUserByUsername_adminEmail_isTheAdminWithItsHash() {
        when(adminAccount.hasEmail("admin@ironvault.example")).thenReturn(true);
        when(adminAccount.passwordHash()).thenReturn("$argon2id$admin");

        UserDetails user = userDetailsService.loadUserByUsername("admin@ironvault.example");

        assertEquals("admin", user.getUsername());
        assertEquals("$argon2id$admin", user.getPassword());
        assertEquals(AuthorityUtils.createAuthorityList("ROLE_ADMIN"), user.getAuthorities().stream().toList());
        assertTrue(user.isEnabled());
        verify(customerService, never()).findByEmail(anyString());
    }

    @Test
    void loadUserByUsername_closedCustomer_isDisabled() {
        when(customerService.findByEmail("ana@example.com"))
                .thenReturn(Optional.of(customer(OffsetDateTime.parse("2026-11-30T09:00:00Z"))));

        assertFalse(userDetailsService.loadUserByUsername("ana@example.com").isEnabled());
    }

    @Test
    void loadUserByUsername_unknownEmail_throwsUsernameNotFound() {
        when(customerService.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThrows(UsernameNotFoundException.class,
                () -> userDetailsService.loadUserByUsername("nobody@example.com"));
    }

    private static Customer customer(OffsetDateTime closedAt) {
        Customer customer = new Customer();
        customer.setId(7L);
        customer.setPasswordHash("$argon2id$fake");
        customer.setClosedAt(closedAt);
        return customer;
    }
}
