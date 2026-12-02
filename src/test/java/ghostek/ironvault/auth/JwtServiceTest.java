package ghostek.ironvault.auth;

import ghostek.ironvault.common.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// The real encoder and decoder beans of SecurityConfig, built without Spring
class JwtServiceTest {

    private static final String SECRET = "a-test-secret-that-is-long-enough-for-hs256";

    private final SecurityConfig securityConfig = new SecurityConfig();
    private final JwtService jwtService = new JwtService(securityConfig.jwtEncoder(SECRET));
    private final JwtDecoder jwtDecoder = securityConfig.jwtDecoder(SECRET);

    @Test
    void generateToken_carriesTheCustomerIdRolesAndAShortLife() {
        Jwt jwt = jwtDecoder.decode(jwtService.generateToken("7", List.of("CUSTOMER")));

        assertEquals("7", jwt.getSubject());
        assertEquals(List.of("CUSTOMER"), jwt.getClaimAsStringList("roles"));
        assertEquals("ironvault", jwt.getClaimAsString("iss"));
        assertEquals(Duration.ofMinutes(15), Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()));
    }

    // A token signed with any other key is refused: the signature is what makes the claims trustworthy
    @Test
    void decode_tokenSignedWithAnotherKey_isRefused() {
        JwtService otherIssuer = new JwtService(securityConfig.jwtEncoder("another-secret-that-is-also-long-enough-x"));
        String forged = otherIssuer.generateToken("7", List.of("ADMIN"));

        assertThrows(JwtException.class, () -> jwtDecoder.decode(forged));
    }

    // Our key, but another issuer: only tokens that IronVault issued are accepted
    @Test
    void decode_tokenFromAnotherIssuer_isRefused() {
        Instant now = Instant.now();
        String token = signedWithOurKey("someone-else", now, now.plusSeconds(60));

        assertThrows(JwtException.class, () -> jwtDecoder.decode(token));
    }

    // Checking the issuer replaces Spring's default checks: the expiry must still be among them
    @Test
    void decode_expiredToken_isRefused() {
        Instant anHourAgo = Instant.now().minus(Duration.ofHours(1));
        String token = signedWithOurKey(JwtService.ISSUER, anHourAgo, anHourAgo.plus(JwtService.ACCESS_TOKEN_TTL));

        assertThrows(JwtException.class, () -> jwtDecoder.decode(token));
    }

    // HS256 needs a key of at least 256 bits: a shorter secret stops the application at start-up
    @Test
    void jwtEncoder_secretShorterThan32Bytes_failsAtStartUp() {
        assertThrows(IllegalStateException.class, () -> securityConfig.jwtEncoder("too-short"));
    }

    private String signedWithOurKey(String issuer, Instant issuedAt, Instant expiresAt) {
        JwtEncoder ourKey = securityConfig.jwtEncoder(SECRET);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .subject("7")
                .build();
        return ourKey.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
