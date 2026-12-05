package app.relentless.sync;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * Where device data and manual logging overlap (FR-DEV-06). Pure functions, so the rules are tested
 * on their own. Daily totals from several apps have theirs in {@link LargestApps}; the logging
 * feature's effective values ({@code OverrideService.effective}) take the device figure over the
 * logged one, with overrides on top.
 */
public final class OverlapRules {

    /** A watch session and a logged workout are the same session when they share this much of the shorter. */
    static final double SESSION_OVERLAP_SHARE = 0.5;

    /** Readings of one type from different apps this close are the same reading (FR-DEV-06). */
    public static final Duration SAME_READING = Duration.ofMinutes(30);

    private OverlapRules() {}

    /**
     * One reading of a type, from one app, for {@link #latestReadingsWin}.
     *
     * @param key what the caller knows the reading by
     * @param origin the app that recorded it; readings with the same origin (or both none) never
     *     outrank each other
     */
    public record Reading<K>(
            K key, Instant at, double value, @Nullable String origin) {}

    /**
     * Which reading counts in each reading's place, when several apps record the same thing (SPEC
     * FR-DEV-06, D74). A reading is outranked by any reading from another app taken in the {@link
     * #SAME_READING} after it, or at the same moment with a larger value: the latest wins, and the
     * larger only breaks a tie. An outranked reading's place goes to whichever reading outranks the
     * one that beat it, and so on, so every reading maps to one that counts. Readings from the same
     * app are all kept. The answer doesn't depend on the order of the list.
     *
     * @return for each reading's key, the key of the reading that counts in its place: its own when
     *     it counts
     */
    public static <K extends Comparable<K>> Map<K, K> latestReadingsWin(Collection<Reading<K>> readings) {
        Comparator<Reading<K>> order = Comparator.<Reading<K>, Instant>comparing(Reading::at)
                .thenComparingDouble(Reading::value)
                .thenComparing(Reading::key);
        List<Reading<K>> sorted = readings.stream().sorted(order).toList();
        Map<K, K> beatenBy = new HashMap<>();
        for (int i = 0; i < sorted.size(); i++) {
            Reading<K> reading = sorted.get(i);
            // Later in the order is later in time, or as late and larger: the last that qualifies wins.
            for (int j = sorted.size() - 1; j > i; j--) {
                Reading<K> other = sorted.get(j);
                if (!Objects.equals(other.origin(), reading.origin())
                        && Duration.between(reading.at(), other.at()).compareTo(SAME_READING) <= 0) {
                    beatenBy.put(reading.key(), other.key());
                    break;
                }
            }
        }
        Map<K, K> counts = new HashMap<>();
        for (Reading<K> reading : sorted) {
            K winner = reading.key();
            while (beatenBy.containsKey(winner)) {
                winner = beatenBy.get(winner);
            }
            counts.put(reading.key(), winner);
        }
        return counts;
    }

    /**
     * One session of a kind (a workout, a night's sleep), from one app, for {@link #longerSessionsWin}.
     *
     * @param key what the caller knows the session by
     * @param origin the app that recorded it; sessions with the same origin (or both none) never
     *     outrank each other
     * @param fixed a session that always counts and outranks any it overlaps, such as one stored before
     *     the server held what it would need to bring the session back
     */
    public record Session<K>(
            K key, Instant start, Instant end, @Nullable String origin, boolean fixed) {

        Duration length() {
            return Duration.between(start, end);
        }

        boolean overlaps(Session<K> other) {
            return start.isBefore(other.end) && other.start.isBefore(end);
        }
    }

    /**
     * Which session counts in each session's place, when several apps record the same one (SPEC
     * FR-DEV-06, D74): sessions of a kind from different apps that overlap are the same session, and
     * the longer wins, whatever the app. The longest are settled first, so each session that doesn't
     * count maps to the one that does: the longest from another app that it overlaps. Sessions from
     * the same app are all kept. The answer doesn't depend on the order of the list.
     *
     * @return for each session's key, the key of the session that counts in its place: its own when
     *     it counts
     */
    public static <K extends Comparable<K>> Map<K, K> longerSessionsWin(Collection<Session<K>> sessions) {
        Comparator<Session<K>> order = Comparator.<Session<K>, Boolean>comparing(s -> !s.fixed())
                .thenComparing(Comparator.<Session<K>, Duration>comparing(Session::length)
                        .reversed())
                .thenComparing(Session::start)
                .thenComparing(Session::key);
        List<Session<K>> kept = new ArrayList<>();
        Map<K, K> counts = new HashMap<>();
        for (Session<K> session : sessions.stream().sorted(order).toList()) {
            Session<K> winner = session.fixed()
                    ? null
                    : kept.stream()
                            .filter(other ->
                                    !Objects.equals(other.origin(), session.origin()) && other.overlaps(session))
                            .findFirst()
                            .orElse(null);
            if (winner == null) {
                kept.add(session);
                counts.put(session.key(), session.key());
            } else {
                counts.put(session.key(), winner.key());
            }
        }
        return counts;
    }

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
