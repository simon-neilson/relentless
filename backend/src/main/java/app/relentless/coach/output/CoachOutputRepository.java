package app.relentless.coach.output;

import app.relentless.coach.CoachTask;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface CoachOutputRepository extends JpaRepository<CoachOutputEntity, UUID> {

    Optional<CoachOutputEntity> findByIdAndUserId(UUID id, UUID userId);

    /** The newest output of a task for a period's first day, whatever its status. */
    Optional<CoachOutputEntity> findFirstByUserIdAndTaskAndPeriodStartOrderByStartedAtDesc(
            UUID userId, CoachTask task, LocalDate periodStart);

    Optional<CoachOutputEntity> findFirstByUserIdAndTaskAndPeriodStartAndStatusOrderByStartedAtDesc(
            UUID userId, CoachTask task, LocalDate periodStart, CoachOutputStatus status);

    Optional<CoachOutputEntity> findFirstByUserIdAndTaskAndSubjectIdAndStatusOrderByStartedAtDesc(
            UUID userId, CoachTask task, UUID subjectId, CoachOutputStatus status);

    List<CoachOutputEntity> findByUserIdAndTaskInAndStatusOrderByPeriodStartDescStartedAtDesc(
            UUID userId, List<CoachTask> tasks, CoachOutputStatus status, Limit limit);

    List<CoachOutputEntity> findByUserIdAndTaskInAndSubjectIdAndStatusOrderByPeriodStartDescStartedAtDesc(
            UUID userId, List<CoachTask> tasks, UUID subjectId, CoachOutputStatus status, Limit limit);

    List<CoachOutputEntity> findByUserIdOrderByStartedAtAsc(UUID userId);

    /** Marks outputs still "generating" long after they started as failed: their run died. */
    @Modifying
    @Query("update CoachOutputEntity o set o.status = app.relentless.coach.output.CoachOutputStatus.FAILED,"
            + " o.failure = 'TIMEOUT', o.finishedAt = :now"
            + " where o.userId = :userId and o.status = app.relentless.coach.output.CoachOutputStatus.GENERATING"
            + " and o.startedAt < :before")
    int failStale(UUID userId, Instant before, Instant now);
}
