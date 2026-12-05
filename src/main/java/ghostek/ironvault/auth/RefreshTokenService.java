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

// Refresh tokens with rotation, as on course page 26: an opaque random value, stored only as its hash, used
// once. Using it gives a new one of the same family; a used one coming back revokes the family
@Service
@RequiredArgsConstructor
public class RefreshTokenService {

    public static final Duration REFRESH_TOKEN_TTL = Duration.ofDays(7);

    // Two tabs reloading at once send the same token a moment apart. Within this window a used token is taken
    // for that, not for a theft, as long as its session is still alive
    static final Duration REUSE_GRACE = Duration.ofSeconds(10);

    private static final SecureRandom RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;

    public record Rotation(String subject, String refreshToken) {
    }

    // A login starts a new family
    @Transactional
    public String issue(String subject) {
        return save(subject, UUID.randomUUID());
    }

    // noRollbackFor: when a used token comes back, the revocation of its family must be saved even though the
    // method then refuses with 401 (by default an unchecked exception would roll it back)
    @Transactional(noRollbackFor = InvalidRefreshTokenException.class)
    public Rotation rotate(String refreshToken) {
        RefreshToken current = refreshTokenRepository.findByTokenHashForUpdate(hash(refreshToken))
                .orElseThrow(() -> new InvalidRefreshTokenException("Unknown refresh token"));
        OffsetDateTime now = OffsetDateTime.now();
        if (current.getRevokedAt() != null && !isConcurrentReuse(current, now)) {
            // Someone has a copy: end the session for the copy and the original alike
            refreshTokenRepository.revokeFamily(current.getFamilyId(), now);
            throw new InvalidRefreshTokenException("Refresh token used twice; session revoked");
        }
        if (!current.getExpiresAt().isAfter(now)) {
            throw new InvalidRefreshTokenException("Refresh token expired");
        }
        if (current.getRevokedAt() == null) {
            current.setRevokedAt(now);
        }
        return new Rotation(current.getSubject(), save(current.getSubject(), current.getFamilyId()));
    }

    // Used moments ago, and its session not ended since (no logout, no theft): another tab, not a copy
    private boolean isConcurrentReuse(RefreshToken token, OffsetDateTime now) {
        return token.getRevokedAt().isAfter(now.minus(REUSE_GRACE))
                && refreshTokenRepository.existsByFamilyIdAndRevokedAtIsNull(token.getFamilyId());
    }

    // Logging out ends the whole session. An unknown token changes nothing: logging out is idempotent
    @Transactional
    public void revoke(String refreshToken) {
        refreshTokenRepository.findByTokenHash(hash(refreshToken))
                .ifPresent(token -> refreshTokenRepository.revokeFamily(token.getFamilyId(), OffsetDateTime.now()));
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
