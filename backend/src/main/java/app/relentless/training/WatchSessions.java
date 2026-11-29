package app.relentless.training;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Exercise sessions the watch recorded, through Health Connect (FR-DEV-06).
 *
 * <p><b>Seam to M5.</b> Until device sync is on {@code main}, {@link UnwiredWatchSessions} finds
 * none, so session calories are estimated. Calls run inside a transaction bound to the user.
 */
public interface WatchSessions {

    /** The watch's active kcal for an exercise session overlapping this time, if there was one. */
    Optional<Integer> overlappingActiveKcal(UUID userId, Instant start, Instant end);
}
