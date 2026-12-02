package app.relentless.auth;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    /** Locks the row, so two refreshes with the same token are handled one after the other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<RefreshToken> findByUserIdAndTokenHash(UUID userId, byte[] tokenHash);

    /** The user's tokens still in use: one per live session, two briefly after a retried refresh. */
    @Query("select t from RefreshToken t where t.userId = :userId and t.revokedAt is null and t.expiresAt > :now")
    List<RefreshToken> findLive(UUID userId, Instant now);

    /** When each of the given sessions signed in: the first token of its family. */
    @Query("select t.familyId, min(t.createdAt) from RefreshToken t"
            + " where t.userId = :userId and t.familyId in :familyIds group by t.familyId")
    List<Object[]> signedInAt(UUID userId, List<UUID> familyIds);

    @Modifying
    @Query("update RefreshToken t set t.revokedAt = :now"
            + " where t.userId = :userId and t.familyId = :familyId and t.revokedAt is null")
    int revokeFamily(UUID userId, UUID familyId, Instant now);
}
