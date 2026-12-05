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

    /** The latest sessions of a status, newest first. */
    List<WorkoutSession> findTop50ByUserIdAndStatusOrderByStartedAtDesc(UUID userId, WorkoutStatus status);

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

    List<WorkoutSession> findByUserIdAndStatusAndSessionTemplateIdInOrderByStartedAtAsc(
            UUID userId, WorkoutStatus status, Collection<UUID> templateIds);

    /** The names of the user's sessions, at any time. */
    @Query("select s.name from WorkoutSession s where s.userId = :userId")
    List<String> findNames(@Param("userId") UUID userId);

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

    /**
     * Sessions whose burn the coach estimated itself: the candidates to reuse an estimate from
     * (D14), newest first. What each was made from is encrypted, so the caller compares it.
     */
    @Query("select s from WorkoutSession s where s.userId = :userId"
            + " and s.status = app.relentless.training.WorkoutStatus.FINISHED"
            + " and s.coachKcal is not null and s.coachTotalKcal is not null and s.coachKcalFrom is null"
            + " and s.kcalStale = false and s.id <> :exclude order by s.startedAt desc")
    List<WorkoutSession> findBurnReferences(@Param("userId") UUID userId, @Param("exclude") UUID exclude);

    /**
     * For each finished session before {@code before} that a watch measured: its name, start, end and
     * the watch's kcal. Only what a learned burn rate needs (SPEC §5.6), not whole sessions.
     */
    @Query("select s.name, s.startedAt, s.endedAt, s.watchKcal from WorkoutSession s"
            + " where s.userId = :userId and s.status = app.relentless.training.WorkoutStatus.FINISHED"
            + " and s.startedAt < :before and s.id <> :exclude"
            + " and s.endedAt is not null and s.watchKcal is not null")
    List<Object[]> watchedBefore(
            @Param("userId") UUID userId, @Param("before") Instant before, @Param("exclude") UUID exclude);
}
