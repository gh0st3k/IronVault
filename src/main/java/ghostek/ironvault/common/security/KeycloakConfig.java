package ghostek.ironvault.common.security;

import ghostek.ironvault.auth.JwtService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.SupplierJwtDecoder;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationProvider;
import org.springframework.security.oauth2.server.resource.authentication.JwtIssuerAuthenticationManagerResolver;

import java.util.Map;

// Keycloak as a second issuer of access tokens (course page 27), only with the profile keycloak. Without it none of
// this exists and the API accepts our own tokens only
@Configuration
@Profile("keycloak")
public class KeycloakConfig {

    // The audience of our API: Keycloak puts it in "aud" through a mapper of the realm. A token Keycloak issued
    // for another application is signed by the same keys but is not meant for us
    static final String AUDIENCE = "ironvault-api";

    // Decodes the RS256 tokens of Keycloak. SupplierJwtDecoder (Spring Security) builds the real decoder on the
    // first token, not at start-up, so the API starts while Keycloak is still booting. The keys come from the JWKS
    // address (jwk-set-uri) and the issuer is compared as a text: the API in a container and a client on the host
    // reach Keycloak by different names but agree on the iss. Besides the default checks (expiry, not-before)
    // it requires the issuer and the audience
    @Bean
    public JwtDecoder keycloakJwtDecoder(@Value("${app.keycloak.issuer}") String issuer,
                                         @Value("${app.keycloak.jwk-set-uri}") String jwkSetUri) {
        return new SupplierJwtDecoder(() -> {
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri)
                    .jwsAlgorithm(SignatureAlgorithm.RS256)
                    .build();
            decoder.setJwtValidator(validator(issuer));
            return decoder;
        });
    }

    // The checks on a Keycloak token once its signature is good: the default ones plus the issuer and the
    // audience. JwtAudienceValidator (Spring Security) refuses a token whose aud does not contain ours. Apart
    // from the decoder so that the tests, which sign with a key of their own, run the very same checks
    static OAuth2TokenValidator<Jwt> validator(String issuer) {
        return JwtValidators.createDefaultWithValidators(
                JwtValidators.createDefaultWithIssuer(issuer), new JwtAudienceValidator(AUDIENCE));
    }

    // Picks the way to check a token by its iss claim. JwtIssuerAuthenticationManagerResolver (Spring Security)
    // reads the iss of the Bearer token and asks the function for an AuthenticationManager; a null (an issuer
    // we do not know) ends in a 401. JwtAuthenticationProvider checks the token with a decoder and turns it into
    // an authentication with a converter
    @Bean
    public JwtIssuerAuthenticationManagerResolver issuerAuthenticationManagerResolver(
            @Value("${app.keycloak.issuer}") String keycloakIssuer,
            JwtDecoder jwtDecoder,
            JwtAuthenticationConverter jwtAuthenticationConverter,
            @Qualifier("keycloakJwtDecoder") JwtDecoder keycloakJwtDecoder) {
        Map<String, AuthenticationManager> managers = Map.of(
                JwtService.ISSUER, manager(jwtDecoder, jwtAuthenticationConverter),
                keycloakIssuer, manager(keycloakJwtDecoder, new KeycloakJwtConverter()));
        return new JwtIssuerAuthenticationManagerResolver(managers::get);
    }

    private static AuthenticationManager manager(JwtDecoder decoder,
                                                 Converter<Jwt, ? extends AbstractAuthenticationToken> converter) {
        JwtAuthenticationProvider provider = new JwtAuthenticationProvider(decoder);
        provider.setJwtAuthenticationConverter(converter);
        return new ProviderManager(provider);
    }
}
