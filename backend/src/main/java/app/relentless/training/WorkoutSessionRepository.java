package app.relentless.training;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface WorkoutSessionRepository extends JpaRepository<WorkoutSession, UUID> {

    Optional<WorkoutSession> findByIdAndUserId(UUID id, UUID userId);

    Optional<WorkoutSession> findByUserIdAndStatus(UUID userId, WorkoutStatus status);

    List<WorkoutSession> findByUserIdAndStatusOrderByStartedAtDesc(UUID userId, WorkoutStatus status);

    List<WorkoutSession> findByUserIdAndStatusAndStartedAtBeforeOrderByStartedAtDesc(
            UUID userId, WorkoutStatus status, Instant before);

    List<WorkoutSession> findByUserIdAndBlockIdAndStatusOrderByStartedAtAsc(
            UUID userId, UUID blockId, WorkoutStatus status);

    List<WorkoutSession> findByUserIdAndStatusAndOccurredOnBetweenOrderByStartedAtAsc(
            UUID userId, WorkoutStatus status, LocalDate from, LocalDate to);

    /** Finished sessions that started at or after a time, oldest first. */
    List<WorkoutSession> findByUserIdAndStatusAndStartedAtGreaterThanEqualOrderByStartedAtAsc(
            UUID userId, WorkoutStatus status, Instant from);

    /** The session whose calories an activity entry carries (FR-TRN-14). */
    Optional<WorkoutSession> findByUserIdAndActivityEntryId(UUID userId, UUID activityEntryId);

    List<WorkoutSession> findByUserIdAndIdIn(UUID userId, Collection<UUID> ids);

    /** Whether the user has a session of this name, ignoring case, at any time. */
    boolean existsByUserIdAndNameIgnoreCase(UUID userId, String name);

    /** Sessions of a status that started before {@code to} and ended after {@code from}. */
    List<WorkoutSession> findByUserIdAndStatusAndStartedAtBeforeAndEndedAtAfter(
            UUID userId, WorkoutStatus status, Instant to, Instant from);
}
