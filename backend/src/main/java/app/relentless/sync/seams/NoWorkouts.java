package app.relentless.sync.seams;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Stands in for M7's workouts: there are none. Delete this class when M7's {@link WorkoutSessions} lands. */
// INTEGRATION(M7): implement WorkoutSessions over training's workouts (overlapping finished workouts;
// attach and detach a watch session's duration, heart rate and calories), then delete this stand-in.
@Component
class NoWorkouts implements WorkoutSessions {

    @Override
    public List<LoggedWorkout> overlapping(UUID userId, Instant from, Instant to) {
        return List.of();
    }

    @Override
    public void attach(UUID userId, UUID workoutId, DeviceExercise exercise) {
        throw new IllegalStateException("There are no workouts yet (M7)");
    }

    @Override
    public void detach(UUID userId, UUID workoutId, String externalId) {
        throw new IllegalStateException("There are no workouts yet (M7)");
    }
}
