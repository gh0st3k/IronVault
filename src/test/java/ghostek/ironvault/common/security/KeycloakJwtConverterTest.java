package ghostek.ironvault.common.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// What Spring sees of a checked Keycloak token: the customer_id as the name and realm_access.roles as ROLE_
// authorities. Spring Security 7 also adds FACTOR_BEARER, so we look at the ROLE_ ones only
class KeycloakJwtConverterTest {

    private final KeycloakJwtConverter converter = new KeycloakJwtConverter();

    @Test
    void convert_customer_nameIsTheCustomerIdAndRolesBecomeAuthorities() {
        AbstractAuthenticationToken authentication = converter.convert(
                token(Map.of("customer_id", "1", "realm_access", Map.of("roles", List.of("CUSTOMER")))));

        assertEquals("1", authentication.getName());
        assertEquals(Set.of("ROLE_CUSTOMER"), roles(authentication));
    }

    @Test
    void convert_adminWithoutCustomerId_nameIsTheSubject() {
        AbstractAuthenticationToken authentication = converter.convert(
                token(Map.of("realm_access", Map.of("roles", List.of("ADMIN")))));

        assertEquals("keycloak-user", authentication.getName());
        assertEquals(Set.of("ROLE_ADMIN"), roles(authentication));
    }

    @Test
    void convert_noCustomerIdAndNotAdmin_isRefused() {
        Jwt customerWithoutId = token(Map.of("realm_access", Map.of("roles", List.of("CUSTOMER"))));
        Jwt noRolesAtAll = token(Map.of());

        assertThrows(InvalidBearerTokenException.class, () -> converter.convert(customerWithoutId));
        assertThrows(InvalidBearerTokenException.class, () -> converter.convert(noRolesAtAll));
    }

    private static Jwt token(Map<String, Object> claims) {
        Instant now = Instant.now();
        return Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("keycloak-user")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(60))
                .claims(all -> all.putAll(claims))
                .build();
    }

    private static Set<String> roles(AbstractAuthenticationToken authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith("ROLE_"))
                .collect(Collectors.toSet());
    }
}
