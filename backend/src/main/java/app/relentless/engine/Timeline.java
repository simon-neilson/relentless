package app.relentless.engine;

import java.time.LocalDate;
import java.util.Collections;
import java.util.NavigableMap;

/**
 * The energy model's results, one per day from the first data up to the requested date, with the
 * parameters that produced them (FR-ENG-04).
 */
public record Timeline(NavigableMap<LocalDate, DayResult> days, EngineParams params) {

    public Timeline {
        days = Collections.unmodifiableNavigableMap(days);
    }

    public static Timeline empty(EngineParams params) {
        return new Timeline(new java.util.TreeMap<>(), params);
    }

    /** The day's result, or null when it's before the first data or after the end. */
    public DayResult on(LocalDate date) {
        return days.get(date);
    }

    public NavigableMap<LocalDate, DayResult> between(LocalDate from, LocalDate to) {
        return days.subMap(from, true, to, true);
    }
}
