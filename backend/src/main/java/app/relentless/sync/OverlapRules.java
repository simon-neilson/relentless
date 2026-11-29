package app.relentless.sync;

import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Where device data and manual logging overlap (FR-DEV-06). Pure functions, so the rules are tested
 * on their own. Steps and active calories need no rule here: Health Connect's daily totals already
 * remove the overlap between apps, and the logging feature's effective values ({@code
 * OverrideService.effective}) take the device figure over the logged one, with overrides on top.
 */
public final class OverlapRules {

    /** A watch session and a logged workout are the same session when they share this much of the shorter. */
    static final double SESSION_OVERLAP_SHARE = 0.5;

    private OverlapRules() {}

    /**
     * Whether a watch session and a logged workout are the same session: they overlap for at least
     * half of the shorter one, so a short warm-up walk before the gym isn't taken for the workout.
     */
    public static boolean sameSession(Instant aStart, Instant aEnd, Instant bStart, Instant bEnd) {
        Instant start = aStart.isAfter(bStart) ? aStart : bStart;
        Instant end = aEnd.isBefore(bEnd) ? aEnd : bEnd;
        if (!end.isAfter(start)) {
            return false;
        }
        long overlap = Duration.between(start, end).toSeconds();
        long shorter = Math.min(
                Duration.between(aStart, aEnd).toSeconds(),
                Duration.between(bStart, bEnd).toSeconds());
        return shorter > 0 && overlap >= SESSION_OVERLAP_SHARE * shorter;
    }

    /**
     * Whether a reading logged by hand and a device reading are the same measurement: the same type
     * (the caller's job), a value within tolerance, and within the time window (FR-DEV-06). For blood
     * pressure both numbers must be within tolerance.
     */
    public static boolean sameReading(
            double tolerance,
            Duration window,
            Instant aAt,
            double aValue,
            @Nullable Double aValue2,
            Instant bAt,
            double bValue,
            @Nullable Double bValue2) {
        if (Duration.between(aAt, bAt).abs().compareTo(window) > 0) {
            return false;
        }
        if (Math.abs(aValue - bValue) > tolerance + 1e-9) {
            return false;
        }
        if (aValue2 == null || bValue2 == null) {
            return aValue2 == null && bValue2 == null;
        }
        return Math.abs(aValue2 - bValue2) <= tolerance + 1e-9;
    }
}
