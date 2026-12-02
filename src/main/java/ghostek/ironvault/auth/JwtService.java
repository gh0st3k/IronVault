package ghostek.ironvault.auth;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

// Signs the access tokens (course page 26, option B). Checking them on each request is the job of the
// resource server and its JwtDecoder bean, not ours
@Service
public class JwtService {

    // A short life: a stolen token is only useful for 15 minutes
    public static final Duration ACCESS_TOKEN_TTL = Duration.ofMinutes(15);

    // Who issued the token. The decoder refuses tokens from anyone else
    public static final String ISSUER = "ironvault";

    private final JwtEncoder jwtEncoder;

    public JwtService(JwtEncoder jwtEncoder) {
        this.jwtEncoder = jwtEncoder;
    }

    // subject: the customer id. roles: without the ROLE_ prefix, the resource server adds it back
    public String generateToken(String subject, List<String> roles) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .issuedAt(now)
                .expiresAt(now.plus(ACCESS_TOKEN_TTL))
                .subject(subject)
                .claim("roles", roles)
                .build();

        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
