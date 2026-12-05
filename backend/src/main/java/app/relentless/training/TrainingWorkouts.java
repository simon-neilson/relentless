package app.relentless.training;

import app.relentless.sync.seams.DeviceExercise;
import app.relentless.sync.seams.LoggedWorkout;
import app.relentless.sync.seams.WorkoutSessions;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Finished gym sessions for device sync (FR-DEV-06): a watch session that overlaps one attaches its
 * calories to it instead of becoming a second activity. The session's own times, sets and notes
 * stay as logged.
 */
@Component
class TrainingWorkouts implements WorkoutSessions {

    private final WorkoutSessionRepository sessions;
    private final WorkoutCalories calories;

    TrainingWorkouts(WorkoutSessionRepository sessions, WorkoutCalories calories) {
        this.sessions = sessions;
        this.calories = calories;
    }

    @Override
    public List<LoggedWorkout> overlapping(UUID userId, Instant from, Instant to) {
        return sessions
                .findByUserIdAndStatusAndStartedAtBeforeAndEndedAtAfter(userId, WorkoutStatus.FINISHED, to, from)
                .stream()
                .map(s -> new LoggedWorkout(s.getId(), s.getStartedAt(), s.getEndedAt()))
                .toList();
    }

    @Override
    public void attach(UUID userId, UUID workoutId, DeviceExercise exercise) {
        calories.attachWatch(userId, workoutId, exercise.fullKcal());
    }

    @Override
    public void detach(UUID userId, UUID workoutId, String externalId) {
        calories.detachWatch(userId, workoutId);
    }
}
