package app.relentless.metrics;

import app.relentless.metrics.MetricStatesApi.FeedingType;
import app.relentless.metrics.MetricStatesApi.MetricAvailability;
import app.relentless.metrics.MetricStatesApi.MetricCause;
import app.relentless.sync.SyncApi.TypeHealth;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The rules that give a metric its state from its data (SPEC FR-MET-02), with no I/O so they can be
 * tested on their own. {@link MetricStateService} gathers what they need.
 */
final class MetricStateRules {

    /** How far back a metric's rhythm is learned from, up to its newest day (FR-DEV-07). */
    static final int RHYTHM_WINDOW_DAYS = 60;

    /** The fewest days with data that a rhythm is learned from. */
    static final int RHYTHM_MIN_DAYS = 4;

    /** Late after this many usual gaps without data. */
    static final int RHYTHM_GAPS = 3;

    /** A learned rhythm is never Late sooner than this many days. */
    static final int RHYTHM_FLOOR_DAYS = 2;

    private MetricStateRules() {}

    /**
     * What the rules decided.
     *
     * @param lastOn the newest day with data, if any
     * @param lateOn the first day it counts as Late, if it can be
     * @param hiddenOn the first day it has no source, having been Late too long
     */
    record Decision(
            MetricAvailability state,
            @Nullable MetricCause cause,
            @Nullable LocalDate lastOn,
            @Nullable LocalDate lateOn,
            @Nullable LocalDate hiddenOn) {

        static Decision of(MetricAvailability state, @Nullable MetricCause cause) {
            return new Decision(state, cause, null, null, null);
        }
    }

    /**
     * A metric fed by devices or logging, from its own days with data.
     *
     * @param days the days with data in the last year, in date order
     * @param types the device types that feed it, with where each stands
     * @param fixedHours the shortest {@code staleAfterHours} of its device types, if any has one
     * @param logged whether the person's own logging can feed it
     * @param phoneSyncedOn the day the phone last synced, if it ever has
     * @param ignoredThrough the newest day the person ignored it through, if they did
     */
    static Decision fed(
            LocalDate today,
            List<LocalDate> days,
            List<FeedingType> types,
            @Nullable Integer fixedHours,
            boolean logged,
            @Nullable LocalDate phoneSyncedOn,
            @Nullable LocalDate ignoredThrough,
            int goneAfterDays) {
        boolean allOff = !types.isEmpty() && types.stream().allMatch(t -> t.health() == TypeHealth.OFF);
        if (allOff && !logged) {
            return Decision.of(MetricAvailability.NO_SOURCE, MetricCause.SWITCHED_OFF);
        }
        boolean notAllowed = types.stream().anyMatch(FeedingType::notAllowed);
        if (days.isEmpty()) {
            MetricCause cause =
                    allOff ? MetricCause.SWITCHED_OFF : notAllowed ? MetricCause.NOT_ALLOWED : MetricCause.NEVER;
            return Decision.of(MetricAvailability.NO_SOURCE, cause);
        }
        LocalDate last = days.getLast();
        int quiet = quietDays(days, fixedHours, goneAfterDays);
        LocalDate lateOn = last.plusDays(quiet + 1L);
        LocalDate hiddenOn = lateOn.plusDays(goneAfterDays);
        boolean late = !today.isBefore(lateOn);
        if (ignoredThrough != null && !last.isAfter(ignoredThrough)) {
            return new Decision(MetricAvailability.IGNORED, MetricCause.IGNORED, last, lateOn, hiddenOn);
        }
        boolean typeIgnored = types.stream().anyMatch(FeedingType::ignored)
                && types.stream().noneMatch(t -> t.health() == TypeHealth.OK);
        if (late && typeIgnored) {
            return new Decision(MetricAvailability.IGNORED, MetricCause.IGNORED, last, lateOn, hiddenOn);
        }
        if (!today.isBefore(hiddenOn)) {
            return new Decision(MetricAvailability.NO_SOURCE, MetricCause.GONE, last, lateOn, hiddenOn);
        }
        boolean failed = types.stream().anyMatch(t -> t.health() == TypeHealth.ERROR);
        if (failed) {
            MetricCause cause = notAllowed ? MetricCause.NOT_ALLOWED : MetricCause.READ_FAILED;
            return new Decision(MetricAvailability.LATE, cause, last, lateOn, hiddenOn);
        }
        if (!late) {
            return new Decision(MetricAvailability.COMING_IN, null, last, lateOn, hiddenOn);
        }
        MetricCause cause;
        boolean fromDevice =
                types.stream().anyMatch(t -> t.health() == TypeHealth.STALE || t.health() == TypeHealth.OK);
        if (!fromDevice) {
            cause = types.isEmpty() || logged ? MetricCause.NOT_LOGGED : MetricCause.STOPPED;
        } else if (phoneSyncedOn == null || phoneSyncedOn.isBefore(today.minusDays(quiet))) {
            cause = MetricCause.PHONE_NOT_SYNCED;
        } else {
            cause = MetricCause.STOPPED;
        }
        return new Decision(MetricAvailability.LATE, cause, last, lateOn, hiddenOn);
    }

    /**
     * How many days without data make a metric Late: its device type's {@code staleAfterHours} where
     * it has one; else three usual gaps between its days with data over the 60 days up to its newest,
     * never under 2; else, with too few days to learn from, {@code goneAfterDays}.
     */
    static int quietDays(List<LocalDate> days, @Nullable Integer fixedHours, int goneAfterDays) {
        if (fixedHours != null) {
            return Math.max(1, (int) Math.ceil(fixedHours / 24.0));
        }
        LocalDate last = days.getLast();
        LocalDate from = last.minusDays(RHYTHM_WINDOW_DAYS - 1L);
        List<LocalDate> recent = days.stream().filter(d -> !d.isBefore(from)).toList();
        if (recent.size() < RHYTHM_MIN_DAYS) {
            return goneAfterDays;
        }
        long span = ChronoUnit.DAYS.between(recent.getFirst(), last);
        double gap = (double) span / (recent.size() - 1);
        return Math.max(RHYTHM_FLOOR_DAYS, (int) Math.ceil(RHYTHM_GAPS * gap));
    }

    /** The order states combine in: Coming in is best, No source worst. */
    static int rank(MetricAvailability state) {
        return switch (state) {
            case COMING_IN -> 3;
            case LATE -> 2;
            case IGNORED -> 1;
            case NO_SOURCE -> 0;
        };
    }

    /** A figure worked out from others: the worst of them when all are needed, else the best. */
    static MetricAvailability combine(List<MetricAvailability> inputs, boolean needsAny) {
        if (inputs.isEmpty()) {
            return MetricAvailability.NO_SOURCE;
        }
        return inputs.stream()
                .reduce((a, b) -> needsAny == (rank(a) >= rank(b)) ? a : b)
                .orElseThrow();
    }
}
