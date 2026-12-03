package app.relentless.engine;

import java.time.LocalDate;
import java.util.List;
import java.util.NavigableMap;

/**
 * A way of smoothing a measurement into a trend (SPEC §5.2), chosen by {@code trend.method}. New
 * methods are added as strategies (FR-ENG-05).
 */
public interface TrendMethod {

    /** The value of {@code trend.method} that selects this method. */
    String name();

    /**
     * The trend on every date from the first reading up to {@code to}, with the dates it started
     * again. Dates before the first reading have no trend and aren't in the map. A change of
     * definition group starts the trend again.
     *
     * @param readings at most one per day, in date order (see {@link Reading#firstPerDay})
     */
    TrendLine line(List<Reading> readings, LocalDate to, EngineParams params);

    /** The trend alone; see {@link #line}. */
    default NavigableMap<LocalDate, Double> trend(List<Reading> readings, LocalDate to, EngineParams params) {
        return line(readings, to, params).values();
    }
}
