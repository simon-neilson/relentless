package app.relentless.sync;

import app.relentless.sync.seams.DeviceOverride;
import java.time.Duration;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * Where device data and manual logging overlap (FR-DEV-06), and how overrides apply on top
 * (FR-HIST-04). Pure functions, so the rules are tested on their own.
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

    /**
     * A day's effective steps (FR-DEV-06, FR-HIST-04): Health Connect's total replaces steps logged
     * by hand, and an override of the day replaces or tops up whichever that is. Excluding the device
     * total falls back to what was logged.
     */
    public static Effective steps(
            @Nullable Integer device, @Nullable Integer logged, @Nullable DeviceOverride override) {
        Effective base = device != null
                ? new Effective(device.doubleValue(), Basis.DEVICE)
                : logged != null ? new Effective(logged.doubleValue(), Basis.LOGGED) : Effective.NONE;
        return applyOverride(base, logged == null ? null : logged.doubleValue(), override);
    }

    /**
     * A day's effective active calories for the energy model, from the source the {@code
     * activity.activeKcalSource} setting chooses (FR-DEV-06), then any override.
     */
    public static Effective activeKcal(
            ActiveKcalSource source,
            @Nullable Double device,
            @Nullable Double logged,
            @Nullable DeviceOverride override) {
        Effective base = switch (source) {
            case DEVICE -> device == null ? Effective.NONE : new Effective(device, Basis.DEVICE);
            case LOGGED -> logged == null ? Effective.NONE : new Effective(logged, Basis.LOGGED);
            case DEVICE_WHEN_AVAILABLE ->
                device != null
                        ? new Effective(device, Basis.DEVICE)
                        : logged == null ? Effective.NONE : new Effective(logged, Basis.LOGGED);
        };
        return applyOverride(base, source == ActiveKcalSource.DEVICE ? null : logged, override);
    }

    private static Effective applyOverride(Effective base, @Nullable Double logged, @Nullable DeviceOverride override) {
        if (override == null) {
            return base;
        }
        Double value = override.value();
        Double baseValue = base.value();
        return switch (override.mode()) {
            case REPLACE -> value == null ? base : new Effective(value, Basis.OVERRIDE);
            case ADD ->
                value == null ? base : new Effective((baseValue == null ? 0 : baseValue) + value, Basis.OVERRIDE);
            case EXCLUDE -> {
                if (base.basis() != Basis.DEVICE) {
                    yield base;
                }
                yield logged == null ? new Effective(null, Basis.OVERRIDE) : new Effective(logged, Basis.LOGGED);
            }
        };
    }

    /** Where an effective value came from. Charts mark overrides (FR-HIST-04). */
    public enum Basis {
        OVERRIDE,
        DEVICE,
        LOGGED,
        NONE
    }

    /** The effective value, null when there is none. */
    public record Effective(@Nullable Double value, Basis basis) {
        static final Effective NONE = new Effective(null, Basis.NONE);
    }

    /** The {@code activity.activeKcalSource} setting. */
    public enum ActiveKcalSource {
        DEVICE,
        LOGGED,
        DEVICE_WHEN_AVAILABLE;

        static ActiveKcalSource fromSetting(String value) {
            return switch (value) {
                case "device" -> DEVICE;
                case "logged" -> LOGGED;
                default -> DEVICE_WHEN_AVAILABLE;
            };
        }
    }
}
