package app.relentless.training;

import static app.relentless.training.TrainingProblems.problem;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Changing a session's name, notes, type or times, and discarding it. A finished session's
 * previous session, records and calories follow (FR-TRN-14, FR-TRN-41). Part of
 * {@link WorkoutService}.
 */
@Component
class WorkoutEdits {

    private final WorkoutSessionRepository sessions;
    private final SessionEnergy energy;
    private final UserCalendar calendar;
    private final WorkoutRefreshes refreshes;
    private final WorkoutCalories calories;
    private final WorkoutReads reads;
    private final TrainingActivities activities;

    WorkoutEdits(
            WorkoutSessionRepository sessions,
            SessionEnergy energy,
            UserCalendar calendar,
            WorkoutRefreshes refreshes,
            WorkoutCalories calories,
            WorkoutReads reads,
            TrainingActivities activities) {
        this.sessions = sessions;
        this.energy = energy;
        this.calendar = calendar;
        this.refreshes = refreshes;
        this.calories = calories;
        this.reads = reads;
        this.activities = activities;
    }

    WorkoutApi.WorkoutView update(UUID userId, UUID workoutId, WorkoutApi.UpdateWorkoutRequest request) {
        WorkoutSession session = reads.load(userId, workoutId);
        if (request.name() != null) {
            session.setName(request.name().strip());
        }
        if (request.notes() != null) {
            session.setNotes(request.notes().strip());
        }
        boolean retyped =
                request.sessionTypeId() != null && !request.sessionTypeId().equals(session.getSessionTypeId());
        if (retyped) {
            // Its energy and counting follow the new type: its day is worked out again (FR-TRN-41).
            session.setSessionTypeId(energy.typeFor(userId, request.sessionTypeId(), null));
            session.markKcalStale();
        }
        Instant movedFrom = null;
        if (request.startedAt() != null || request.endedAt() != null) {
            Instant start = request.startedAt() == null ? session.getStartedAt() : request.startedAt();
            Instant end = request.endedAt() == null ? session.getEndedAt() : request.endedAt();
            if (end != null && end.isBefore(start)) {
                throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "A session ends after it starts.");
            }
            if (end != null && !session.isFinished() && request.endedAt() != null) {
                throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "Finish the session to set when it ended.");
            }
            movedFrom = start.isBefore(session.getStartedAt()) ? start : session.getStartedAt();
            boolean resized = end != null
                    && session.getEndedAt() != null
                    && !Duration.between(start, end)
                            .equals(Duration.between(session.getStartedAt(), session.getEndedAt()));
            session.setTimes(start, end, calendar.dateOf(userId, start));
            if (resized) {
                // The coach's burn estimate reads how long the session took.
                session.markKcalStale();
            }
        }
        sessions.saveAndFlush(session);
        if (session.isFinished()) {
            if (movedFrom != null) {
                // Later sessions' previous session and records depend on this one's time, and
                // its activity entry carries its day and length (FR-TRN-14).
                refreshes.refreshFrom(userId, movedFrom);
                calories.record(userId, session);
            } else if (retyped) {
                refreshes.refresh(userId, session);
                calories.record(userId, session);
            } else {
                refreshes.refresh(userId, session);
            }
        }
        return reads.view(userId, session);
    }

    /** Discards a session and everything logged in it, with its activity entry. */
    void discard(UUID userId, UUID workoutId) {
        WorkoutSession session = reads.load(userId, workoutId);
        if (session.getActivityEntryId() != null) {
            activities.remove(userId, session.getId(), session.getActivityEntryId());
        }
        sessions.delete(session);
        sessions.flush();
    }
}
