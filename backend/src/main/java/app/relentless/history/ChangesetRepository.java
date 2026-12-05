package app.relentless.history;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface ChangesetRepository extends JpaRepository<Changeset, UUID> {

    Optional<Changeset> findByIdAndUserId(UUID id, UUID userId);

    /** The user's most recent changeset, locked, so two syncs can't both carry it on. */
    @Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<Changeset> findFirstByUserIdOrderByCreatedAtDesc(UUID userId);

    Optional<Changeset> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

    List<Changeset> findByUserIdAndIdIn(UUID userId, List<UUID> ids);

    List<Changeset> findByUserIdAndCreatedAtAfterOrderByCreatedAtAsc(UUID userId, Instant after);

    List<Changeset> findByUserIdOrderByCreatedAtAsc(UUID userId);

    Optional<Changeset> findFirstByUserIdAndRevertedAtIsNullAndOriginNotInOrderByCreatedAtDesc(
            UUID userId, List<ChangeOrigin> excluded);
}
