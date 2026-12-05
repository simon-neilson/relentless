package app.relentless.engine;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Exponential smoothing in the style of <i>The Hacker's Diet</i> (SPEC §5.2):
 *
 * <pre>
 * T₁ = W₁
 * Tₜ = Tₜ₋₁ + α · (Wₜ − Tₜ₋₁)   on days with a reading
 * Tₜ = Tₜ₋₁                     on days without
 * </pre>
 *
 * with {@code α = trend.weightAlpha}. The trend starts again, rather than lagging for weeks behind a
 * reading that no longer holds:
 *
 * <ul>
 *   <li>from a reading in a new definition group (FR-MEAS-05);
 *   <li>from the first reading after more than {@code trend.restartGapDays} days without one;
 *   <li>from the mean of {@code trend.restartReadings} readings in a row, inside a week, that each
 *       sat more than {@code trend.restartPct}% of the trend away from it, on the same side. Inside a
 *       week, so a sudden shift counts but the ordinary lag of a trend behind a steady change, read
 *       once a week, doesn't.
 * </ul>
 *
 * A setting of 0 turns its rule off.
 */
public final class EwmaTrend implements TrendMethod {

    public static final String NAME = "ewma";

    /** The days a run of readings away from the trend must fall inside to start it again. */
    static final int RUN_DAYS = 7;

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public TrendLine line(List<Reading> readings, LocalDate to, EngineParams params) {
        if (readings.isEmpty() || readings.getFirst().date().isAfter(to)) {
            return TrendLine.empty();
        }
        NavigableMap<LocalDate, Double> trend = new TreeMap<>();
        NavigableSet<LocalDate> restarts = new TreeSet<>();
        double alpha = params.trendWeightAlpha();
        int gapDays = params.trendRestartGapDays();
        int runNeeded = params.trendRestartReadings();
        double away = params.trendRestartPct() / 100;
        Double current = null;
        LocalDate lastRead = null;
        int group = readings.getFirst().definitionGroup();
        List<Reading> run = new ArrayList<>();
        int runSide = 0;
        int next = 0;
        for (LocalDate day = readings.getFirst().date(); !day.isAfter(to); day = day.plusDays(1)) {
            if (next < readings.size() && readings.get(next).date().equals(day)) {
                Reading reading = readings.get(next++);
                double value = reading.value();
                boolean newGroup = current != null && reading.definitionGroup() != group;
                boolean afterGap = current != null && gapDays > 0 && ChronoUnit.DAYS.between(lastRead, day) > gapDays;
                if (current == null || newGroup || afterGap) {
                    if (current != null) {
                        restarts.add(day);
                    }
                    current = value;
                    group = reading.definitionGroup();
                    run.clear();
                    runSide = 0;
                } else {
                    int side = side(value, current, away);
                    if (side == 0 || runNeeded <= 0) {
                        run.clear();
                        runSide = 0;
                    } else {
                        if (side != runSide) {
                            run.clear();
                            runSide = side;
                        }
                        run.add(reading);
                        while (run.getFirst().date().isBefore(day.minusDays(RUN_DAYS - 1L))) {
                            run.removeFirst();
                        }
                    }
                    if (runNeeded > 0 && run.size() >= runNeeded) {
                        // The trend no longer describes the readings: start again from them.
                        current = run.stream()
                                .mapToDouble(Reading::value)
                                .average()
                                .orElseThrow();
                        restarts.add(day);
                        run.clear();
                        runSide = 0;
                    } else {
                        current = current + alpha * (value - current);
                    }
                }
                lastRead = day;
            }
            trend.put(day, current);
        }
        return new TrendLine(trend, restarts);
    }

    /** +1 when the reading sits more than {@code away} of the trend above it, −1 below, else 0. */
    private static int side(double value, double trend, double away) {
        double gap = Math.abs(trend) * away;
        if (value > trend + gap) {
            return 1;
        }
        return value < trend - gap ? -1 : 0;
    }
}
