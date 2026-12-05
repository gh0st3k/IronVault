package ghostek.ironvault.auth;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

// Refresh tokens, as on course page 26: an opaque random value, stored only as its hash
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    public static final Duration REFRESH_TOKEN_TTL = Duration.ofDays(7);

    private static final SecureRandom RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;

    // A login starts a new family
    @Transactional
    public String issue(String subject) {
        return save(subject, UUID.randomUUID());
    }

    private String save(String subject, UUID familyId) {
        // 256 random bits, written in the URL-safe Base64 alphabet so they fit in a cookie as they are
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String refreshToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        RefreshToken token = new RefreshToken();
        token.setTokenHash(hash(refreshToken));
        token.setSubject(subject);
        token.setFamilyId(familyId);
        token.setExpiresAt(OffsetDateTime.now().plus(REFRESH_TOKEN_TTL));
        refreshTokenRepository.save(token);
        return refreshToken;
    }

    // SHA-256 is enough here, unlike for passwords: the token is 256 random bits, so there is nothing to guess
    // and no need for a slow hash like Argon2
    static String hash(String refreshToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(refreshToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java runtime has SHA-256", e);
        }
    }
}
