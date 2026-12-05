package app.relentless.engine;

import java.time.LocalDate;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * A measurement's trend (SPEC §5.2) with the dates it started again from fresh readings.
 *
 * @param values the trend on every date from the first reading on
 * @param restarts the dates the trend started again: the measurement's definition changed
 *     (FR-MEAS-05), the first reading after a long gap, or recent readings that all sat well away from
 *     the trend. A change in trend across one isn't a change in the measurement
 */
public record TrendLine(NavigableMap<LocalDate, Double> values, NavigableSet<LocalDate> restarts) {

    public static TrendLine empty() {
        return new TrendLine(new TreeMap<>(), new TreeSet<>());
    }

    /** The last restart on or before {@code date}, or null. */
    public LocalDate restartOnOrBefore(LocalDate date) {
        return restarts.floor(date);
    }
}
