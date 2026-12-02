package ghostek.ironvault.common.security;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

// MockMvc requests on behalf of someone: a ready-made token authentication with the subject and the roles a
// real login gives, without signing anything. The real signing and checking path is tested in ApiSecurityTest.
// Use: mockMvc.perform(get("/api/customers/{id}", id).with(asCustomer(id)))
public final class TestTokens {

    private TestTokens() {
    }

    // A customer: the subject is the customer id, the role CUSTOMER
    public static RequestPostProcessor asCustomer(Long customerId) {
        return as(String.valueOf(customerId), "CUSTOMER");
    }

    // An administrator is not a customer, so its subject never matches a customer id
    public static RequestPostProcessor asAdmin() {
        return as("admin", "ADMIN");
    }

    private static RequestPostProcessor as(String subject, String role) {
        return jwt()
                .jwt(token -> token.subject(subject).claim("roles", List.of(role)))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
