package app.relentless.sync;

import app.relentless.sync.seams.DeviceExercise;
import app.relentless.sync.seams.LoggedWorkout;
import app.relentless.sync.seams.WorkoutSessions;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/** Workouts in memory, standing in for M7's in tests. */
@Primary
@Component
public class FakeWorkouts implements WorkoutSessions {

    private final Map<UUID, UUID> owners = new ConcurrentHashMap<>();
    private final Map<UUID, LoggedWorkout> workouts = new ConcurrentHashMap<>();
    private final Map<UUID, DeviceExercise> attached = new ConcurrentHashMap<>();

    public UUID log(UUID userId, Instant start, Instant end) {
        UUID id = UUID.randomUUID();
        owners.put(id, userId);
        workouts.put(id, new LoggedWorkout(id, start, end));
        return id;
    }

    public DeviceExercise attachedTo(UUID workoutId) {
        return attached.get(workoutId);
    }

    @Override
    public List<LoggedWorkout> overlapping(UUID userId, Instant from, Instant to) {
        return workouts.values().stream()
                .filter(w -> owners.get(w.id()).equals(userId))
                .filter(w -> w.startedAt().isBefore(to) && w.endedAt().isAfter(from))
                .toList();
    }

    @Override
    public void attach(UUID userId, UUID workoutId, DeviceExercise exercise) {
        attached.put(workoutId, exercise);
    }

    @Override
    public void detach(UUID userId, UUID workoutId, String externalId) {
        attached.remove(workoutId);
    }
}
