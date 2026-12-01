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
 * @param totalKcal the calories burnt over the session, resting included, if the device gave them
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

    /**
     * The session's full burn, as a workout counts it (SPEC §5.4): its total where the device gave
     * one, otherwise its active kcal. Null with neither.
     */
    public @Nullable Double fullKcal() {
        return totalKcal != null ? totalKcal : activeKcal;
    }

    public long durationMinutes() {
        return java.time.Duration.between(startAt, endAt).toMinutes();
    }
}
