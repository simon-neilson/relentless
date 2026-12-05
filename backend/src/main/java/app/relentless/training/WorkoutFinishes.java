package app.relentless.training;

import static app.relentless.training.TrainingProblems.problem;

import app.relentless.sessions.SessionRecordedTotals;
import app.relentless.sessions.SessionRegistry;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Finishing a session (FR-TRN-13, FR-TRN-14): its end, records and calories, the totals its type
 * records (FR-TRN-39), and the block, once its last session is done. Part of {@link WorkoutService}.
 */
@Component
class WorkoutFinishes {

    private final WorkoutSessionRepository sessions;
    private final SessionEnergy energy;
    private final WorkoutRefreshes refreshes;
    private final WorkoutCalories calories;
    private final SessionRecordedTotals recordedTotals;
    private final WorkoutReads reads;
    private final BlockService blocks;
    private final Clock clock;

    WorkoutFinishes(
            WorkoutSessionRepository sessions,
            SessionEnergy energy,
            WorkoutRefreshes refreshes,
            WorkoutCalories calories,
            SessionRecordedTotals recordedTotals,
            WorkoutReads reads,
            BlockService blocks,
            Clock clock) {
        this.sessions = sessions;
        this.energy = energy;
        this.refreshes = refreshes;
        this.calories = calories;
        this.recordedTotals = recordedTotals;
        this.reads = reads;
        this.blocks = blocks;
        this.clock = clock;
    }

    WorkoutApi.WorkoutView finish(UUID userId, UUID workoutId, WorkoutApi.FinishWorkoutRequest request) {
        WorkoutSession session = reads.load(userId, workoutId);
        if (session.isFinished()) {
            return reads.view(userId, session);
        }
        Instant end = request == null || request.endedAt() == null ? clock.instant() : request.endedAt();
        if (end.isBefore(session.getStartedAt())) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "A session ends after it starts.");
        }
        session.finish(end);
        if (request != null) {
            session.setWorn(request.wearKcal(), request.heartRateAvg(), request.heartRateMax());
        }
        sessions.saveAndFlush(session);
        refreshes.refresh(userId, session);
        calories.record(userId, session);
        Map<String, BigDecimal> totals = request == null ? null : request.totals();
        if (totals != null && !totals.isEmpty()) {
            recordTotals(userId, session, totals);
        }
        if (session.getBlockId() != null) {
            blocks.active(userId)
                    .filter(b -> Objects.equals(b.getId(), session.getBlockId()))
                    .filter(b -> reads.cursor(userId, b).complete())
                    .ifPresent(blocks::complete);
        }
        return reads.view(userId, session);
    }

    /** The figures the session recorded for its type's recorded totals (FR-TRN-39). */
    private void recordTotals(UUID userId, WorkoutSession session, Map<String, BigDecimal> totals) {
        SessionRegistry.Type type = energy.type(userId, session)
                .filter(t -> t.id() != null)
                .orElseThrow(
                        () -> problem(HttpStatus.UNPROCESSABLE_CONTENT, "Only a session with a type records totals."));
        UUID entry = session.getActivityEntryId();
        if (entry == null) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "This session has no entry to hold its totals.");
        }
        recordedTotals.record(userId, type, entry, session.getOccurredOn(), totals);
    }
}
