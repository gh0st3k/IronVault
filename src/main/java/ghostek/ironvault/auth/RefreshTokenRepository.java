package ghostek.ironvault.auth;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    // PESSIMISTIC_WRITE (SELECT ... FOR NO KEY UPDATE on PostgreSQL): two refreshes with the same token (two tabs
    // reloading at once) take turns, so the second one sees the token already used, with the first one's new
    // token already saved
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RefreshToken r where r.tokenHash = :tokenHash")
    Optional<RefreshToken> findByTokenHashForUpdate(String tokenHash);

    // Whether the session still has a token in use, that is, it was neither logged out nor revoked
    boolean existsByFamilyIdAndRevokedAtIsNull(UUID familyId);

    // One UPDATE for every token of the session still in use
    @Modifying
    @Query("update RefreshToken r set r.revokedAt = :now where r.familyId = :familyId and r.revokedAt is null")
    int revokeFamily(UUID familyId, OffsetDateTime now);
}
