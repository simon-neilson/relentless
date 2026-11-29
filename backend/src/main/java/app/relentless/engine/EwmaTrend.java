package app.relentless.engine;

import java.time.LocalDate;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;

/**
 * Exponential smoothing in the style of <i>The Hacker's Diet</i> (SPEC §5.2):
 *
 * <pre>
 * T₁ = W₁
 * Tₜ = Tₜ₋₁ + α · (Wₜ − Tₜ₋₁)   on days with a reading
 * Tₜ = Tₜ₋₁                     on days without
 * </pre>
 *
 * with {@code α = trend.weightAlpha}.
 */
public final class EwmaTrend implements TrendMethod {

    public static final String NAME = "ewma";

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
        double alpha = params.trendWeightAlpha();
        Double current = null;
        int group = readings.getFirst().definitionGroup();
        int next = 0;
        for (LocalDate day = readings.getFirst().date(); !day.isAfter(to); day = day.plusDays(1)) {
            if (next < readings.size() && readings.get(next).date().equals(day)) {
                Reading reading = readings.get(next++);
                if (current == null || reading.definitionGroup() != group) {
                    current = reading.value();
                    group = reading.definitionGroup();
                } else {
                    current = current + alpha * (reading.value() - current);
                }
            }
            trend.put(day, current);
        }
        return trend;
    }
}
