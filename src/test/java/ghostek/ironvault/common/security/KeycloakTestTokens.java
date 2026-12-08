package ghostek.ironvault.common.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

// Tokens as Keycloak writes them, signed with an RSA key of the test (RS256, like Keycloak): no Keycloak is
// started. The tests give the application the public half of this key in place of the JWKS address
final class KeycloakTestTokens {

    static final String ISSUER = "http://localhost:8180/realms/ironvault";

    private static final KeyPair KEYS = newKeys();

    private KeycloakTestTokens() {
    }

    static RSAPublicKey publicKey() {
        return (RSAPublicKey) KEYS.getPublic();
    }

    // A customer: the customer_id of the data and the realm role CUSTOMER
    static String customer(long customerId) {
        return token(ISSUER, "ironvault-api", Duration.ofMinutes(5), String.valueOf(customerId), List.of("CUSTOMER"));
    }

    // An administrator has no customer_id
    static String admin() {
        return token(ISSUER, "ironvault-api", Duration.ofMinutes(5), null, List.of("ADMIN"));
    }

    // Any token, to change one thing at a time: who issued it, for whom, how long it lives (a negative time is
    // already expired), who it is about and which roles it carries
    static String token(String issuer, String audience, Duration lifetime, String customerId, List<String> roles) {
        Instant now = Instant.now();
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .subject("5b0f3c1e-keycloak-user")
                .audience(audience)
                .issueTime(Date.from(now.minus(Duration.ofHours(1))))
                .expirationTime(Date.from(now.plus(lifetime)))
                .claim("realm_access", Map.of("roles", roles));
        if (customerId != null) {
            claims.claim("customer_id", customerId);
        }
        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims.build());
            jwt.sign(new RSASSASigner((RSAPrivateKey) KEYS.getPrivate()));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static KeyPair newKeys() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
