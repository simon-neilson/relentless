package app.relentless.sync.seams;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A day's activity from Health Connect's daily totals, as one activity entry (FR-ACT-03, FR-DEV-02).
 * Each value is null when the type is off or has no data that day.
 *
 * @param steps Health Connect's total, which removes overlap between apps by the user's app priority
 *     (FR-DEV-06); never a sum of raw records
 * @param stepsByHour 24 hourly totals from midnight, or null
 * @param activeKcal worked out as {@link #activeKcalMethod} says (FR-DEV-06)
 * @param asOf when the totals were read; for today, the day so far
 */
public record DeviceDay(
        LocalDate date,
        @Nullable Integer steps,
        @Nullable List<Integer> stepsByHour,
        @Nullable Double totalKcal,
        @Nullable Double activeKcal,
        ActiveKcalMethod activeKcalMethod,
        @Nullable Double distanceM,
        @Nullable Double floors,
        Instant asOf,
        DeviceProvenance provenance)
        implements DeviceEntry {}
