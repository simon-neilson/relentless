package app.relentless.sync.seams;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * An exercise session from Health Connect: as an activity entry of its own, or attached to a workout
 * logged in the app (FR-DEV-06).
 *
 * @param externalId Health Connect's record id
 * @param exerciseType Health Connect's exercise type, such as {@code STRENGTH_TRAINING}
 * @param title the session's title in the app that wrote it, if any
 * @param activeKcal worked out as {@link #activeKcalMethod} says
 */
public record DeviceExercise(
        String externalId,
        Instant startAt,
        Instant endAt,
        String exerciseType,
        @Nullable String title,
        @Nullable Double totalKcal,
        @Nullable Double activeKcal,
        ActiveKcalMethod activeKcalMethod,
        @Nullable Double distanceM,
        @Nullable Integer minHeartRate,
        @Nullable Double avgHeartRate,
        @Nullable Integer maxHeartRate,
        DeviceProvenance provenance)
        implements DeviceEntry {

    public long durationMinutes() {
        return java.time.Duration.between(startAt, endAt).toMinutes();
    }
}
