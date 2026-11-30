package app.relentless.training;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    /**
     * Finished sessions waiting for the coach's burn estimate, or whose sets changed since it,
     * newest first (FR-TRN-14).
     */
    @Query("select s.id from WorkoutSession s where s.userId = :userId"
            + " and s.status = app.relentless.training.WorkoutStatus.FINISHED"
            + " and (s.coachKcal is null or s.kcalStale = true) order by s.startedAt desc")
    List<UUID> findPendingBurns(@Param("userId") UUID userId);
}
