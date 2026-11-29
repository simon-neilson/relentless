package app.relentless.training;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Exercise sessions the watch recorded, through Health Connect (FR-DEV-06). Device sync implements
 * it ({@code sync.WatchWorkoutLinks}). Calls run inside a transaction bound to the user.
 */
public interface WatchSessions {

    /**
     * The watch's active kcal for a finished workout: from a watch session already attached to it,
     * or else one that overlaps it as the same session, which the workout then takes over so its
     * calories aren't counted twice.
     */
    Optional<Integer> claim(UUID userId, UUID workoutId, Instant start, Instant end);
}
