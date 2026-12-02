package ghostek.ironvault.common.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

// What Spring sees of a checked token: the customer id as the name, the roles claim as ROLE_ authorities.
// Spring Security 7 also adds FACTOR_BEARER (how the user proved who they are), so we look at roles and scopes only
class JwtAuthenticationConverterTest {

    private final JwtAuthenticationConverter converter = new SecurityConfig().jwtAuthenticationConverter();

    @Test
    void convert_rolesClaim_becomesRoleAuthorities() {
        AbstractAuthenticationToken authentication = converter.convert(token(List.of("CUSTOMER", "ADMIN")));

        assertEquals("7", authentication.getName());
        assertEquals(Set.of("ROLE_CUSTOMER", "ROLE_ADMIN"), rolesAndScopes(authentication));
    }

    // Spring's default reads a "scope" claim instead; a token without roles must give no authority at all
    @Test
    void convert_noRolesClaim_givesNoAuthorities() {
        AbstractAuthenticationToken authentication = converter.convert(token(List.of()));

        assertEquals(Set.of(), rolesAndScopes(authentication));
    }

    private static Jwt token(List<String> roles) {
        Instant now = Instant.now();
        return Jwt.withTokenValue("token")
                .header("alg", "HS256")
                .subject("7")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(60))
                .claim("roles", roles)
                .claim("scope", "read")
                .build();
    }

    private static Set<String> rolesAndScopes(AbstractAuthenticationToken authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith("ROLE_") || authority.startsWith("SCOPE_"))
                .collect(Collectors.toSet());
    }
}
