package app.relentless.engine;

import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * The mean of the readings in the last {@code trend.windowDays} days, like the old sheet's
 * weight_avg (SPEC §5.2). A day with no reading in its window keeps the previous trend, as the
 * exponential method does. Only readings from the current definition group count.
 */
public final class RollingMeanTrend implements TrendMethod {

    public static final String NAME = "rollingMean";

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public NavigableMap<LocalDate, Double> trend(List<Reading> readings, LocalDate to, EngineParams params) {
        NavigableMap<LocalDate, Double> trend = new TreeMap<>();
        if (readings.isEmpty() || readings.getFirst().date().isAfter(to)) {
            return trend;
        }
        int window = params.trendWindowDays();
        Deque<Reading> inWindow = new ArrayDeque<>();
        Double current = null;
        int next = 0;
        for (LocalDate day = readings.getFirst().date(); !day.isAfter(to); day = day.plusDays(1)) {
            if (next < readings.size() && readings.get(next).date().equals(day)) {
                Reading reading = readings.get(next++);
                if (!inWindow.isEmpty() && inWindow.peekLast().definitionGroup() != reading.definitionGroup()) {
                    inWindow.clear();
                }
                inWindow.addLast(reading);
            }
            LocalDate oldest = day.minusDays(window - 1L);
            while (!inWindow.isEmpty() && inWindow.peekFirst().date().isBefore(oldest)) {
                inWindow.removeFirst();
            }
            if (!inWindow.isEmpty()) {
                // Summed afresh each day (the window is short), so rounding never builds up.
                current =
                        inWindow.stream().mapToDouble(Reading::value).average().orElseThrow();
            }
            trend.put(day, current);
        }
        return trend;
    }
}
