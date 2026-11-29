package app.relentless.sync.seams;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Workouts logged in the app (M7 owns training). A watch session that overlaps one attaches its
 * duration, heart rate and calories to it instead of becoming a second activity (FR-DEV-06).
 */
public interface WorkoutSessions {

    /** Workouts with a start and end that overlap the period at all. */
    List<LoggedWorkout> overlapping(UUID userId, Instant from, Instant to);

    /** Attaches a watch session's figures to a workout, or updates them. */
    void attach(UUID userId, UUID workoutId, DeviceExercise exercise);

    /** Takes a watch session's figures off a workout, because the record was deleted or data removed. */
    void detach(UUID userId, UUID workoutId, String externalId);
}
