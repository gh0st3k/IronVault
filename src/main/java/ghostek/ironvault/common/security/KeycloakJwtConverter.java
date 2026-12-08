package ghostek.ironvault.common.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

import java.util.Collection;
import java.util.List;
import java.util.Map;

// Turns a checked Keycloak token into the same kind of authentication our own tokens give, so every
// @PreAuthorize rule works unchanged (course page 27). Keycloak keeps the roles in the nested claim
// realm_access.roles, and the customer id in a claim of its own, customer_id, added by a mapper in the realm
public class KeycloakJwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    static final String CUSTOMER_ID_CLAIM = "customer_id";

    // JwtAuthenticationConverter (Spring Security) builds the authentication from the token: the authorities come
    // from the function given to it, and setPrincipalClaimName picks the claim that becomes getName()
    private final JwtAuthenticationConverter customerConverter = converter(CUSTOMER_ID_CLAIM);

    // An administrator is not a customer and has no customer_id: its name is the subject, as "admin" is for ours
    private final JwtAuthenticationConverter adminConverter = converter("sub");

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        if (jwt.getClaimAsString(CUSTOMER_ID_CLAIM) != null) {
            return customerConverter.convert(jwt);
        }
        if (roles(jwt).contains("ADMIN")) {
            return adminConverter.convert(jwt);
        }
        // Neither a customer nor an administrator. An AuthenticationException ends in the entry point: 401
        throw new InvalidBearerTokenException("The token has no customer_id and is not an administrator's");
    }

    private static JwtAuthenticationConverter converter(String principalClaim) {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(KeycloakJwtConverter::authorities);
        converter.setPrincipalClaimName(principalClaim);
        return converter;
    }

    private static Collection<GrantedAuthority> authorities(Jwt jwt) {
        return roles(jwt).stream()
                .<GrantedAuthority>map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                .toList();
    }

    private static List<String> roles(Jwt jwt) {
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess != null && realmAccess.get("roles") instanceof List<?> roles) {
            return roles.stream().map(Object::toString).toList();
        }
        return List.of();
    }
}
