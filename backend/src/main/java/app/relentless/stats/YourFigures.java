package app.relentless.stats;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.logging.MeasurementTypeCatalog;
import app.relentless.stats.source.DailyValue;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The person's own figures, for setting goals from them (FR-GOAL-14): each metric with data on at
 * least {@value #MIN_DAYS} of the last {@value #WINDOW_DAYS} days, with its average over those days
 * (or the latest trend, for a level such as weight) and which way it has moved.
 */
@Service
public class YourFigures {

    /** The days looked back over. */
    static final int WINDOW_DAYS = 30;

    /** The days with data a metric needs to count as the person's own figure. */
    static final int MIN_DAYS = 14;

    /** An average that moved less than this share between the window's halves held steady. */
    static final double STEADY_AVERAGE = 0.03;

    /** A trend that moved less than this share over the window held steady. */
    static final double STEADY_TREND = 0.005;

    /**
     * The everyday metrics a goal can start from, beside the measurement types. Session metrics
     * aren't daily, so they're left to the coach's reading of them.
     */
    static final List<String> METRICS = List.of(
            "activity.steps",
            "activity.activeMinutes",
            "activity.activeHours",
            "activity.longestStillHours",
            "sleep.duration",
            "heart.resting",
            "weight.trend",
            "intake.kcal",
            "intake.protein",
            "intake.fibre",
            "alcohol.stdDrinks",
            "meals.count");

    /** How the figure was read. */
    public enum FigureKind {
        /** The average over the days with data. */
        AVERAGE,
        /** The latest trend, for a level such as weight. */
        LATEST_TREND
    }

    /** Which way the figure has moved over the window. */
    public enum Direction {
        UP,
        DOWN,
        STEADY
    }

    /**
     * One of the person's figures.
     *
     * @param days the days in the window with data
     * @param change how far it moved: the later half's average less the earlier half's, or the
     *     trend's change over the window, signed
     */
    public record YourFigure(
            String metric,
            String label,
            String unit,
            FigureKind kind,
            double figure,
            int days,
            Direction direction,
            double change) {}

    private final RowLevelSecurity rowLevelSecurity;
    private final SnapshotLoader loader;
    private final Metrics metrics;
    private final MeasurementTypeCatalog types;

    YourFigures(
            RowLevelSecurity rowLevelSecurity, SnapshotLoader loader, Metrics metrics, MeasurementTypeCatalog types) {
        this.rowLevelSecurity = rowLevelSecurity;
        this.loader = loader;
        this.metrics = metrics;
        this.types = types;
    }

    /** The person's figures, most days of data first. */
    @Transactional(readOnly = true)
    public List<YourFigure> of(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return ofBound(userId);
    }

    /** As {@link #of}, for callers already inside a transaction bound to the user. */
    public List<YourFigure> ofBound(UUID userId) {
        Snapshot snapshot = loader.load(userId);
        List<String> wanted = Stream.concat(
                        METRICS.stream(), types.all().stream().map(t -> "measurement." + t.key() + ".trend"))
                .distinct()
                .toList();
        List<YourFigure> found = new ArrayList<>();
        for (String metric : wanted) {
            if (!Metrics.isKnown(metric, snapshot)) {
                continue;
            }
            figure(metric, snapshot).ifPresent(found::add);
        }
        found.sort((a, b) -> Integer.compare(b.days(), a.days()));
        return found;
    }

    private Optional<YourFigure> figure(String metric, Snapshot snapshot) {
        LocalDate today = snapshot.today();
        boolean trend = Metrics.isTrend(metric);
        // A trend reads up to today; a daily figure only complete days, so today's partial steps
        // don't pull the average down.
        LocalDate to = trend ? today : today.minusDays(1);
        LocalDate from = to.minusDays(WINDOW_DAYS - 1);
        MetricSeries series = metrics.series(metric, snapshot, from, to);
        if (!series.available()) {
            return Optional.empty();
        }
        List<DailyValue> values = series.values().stream()
                .filter(v -> !v.partial()
                        && v.value() != 0
                        && !v.date().isBefore(from)
                        && !v.date().isAfter(to))
                .toList();
        if (values.size() < MIN_DAYS) {
            return Optional.empty();
        }
        if (trend) {
            // A trend has a figure every day between readings; one reading makes a flat line.
            long readings = series.dayWeights().keySet().stream()
                    .filter(d -> !d.isBefore(from) && !d.isAfter(to))
                    .count();
            if (readings < 2) {
                return Optional.empty();
            }
            double latest = values.getLast().value();
            double change = latest - values.getFirst().value();
            return Optional.of(new YourFigure(
                    metric,
                    series.label(),
                    series.unit(),
                    FigureKind.LATEST_TREND,
                    latest,
                    values.size(),
                    direction(change, latest, STEADY_TREND),
                    change));
        }
        double average =
                values.stream().mapToDouble(DailyValue::value).average().orElse(0);
        LocalDate middle = from.plusDays(WINDOW_DAYS / 2);
        double earlier = mean(values.stream().filter(v -> v.date().isBefore(middle)));
        double later = mean(values.stream().filter(v -> !v.date().isBefore(middle)));
        double change = Double.isNaN(earlier) || Double.isNaN(later) ? 0 : later - earlier;
        return Optional.of(new YourFigure(
                metric,
                series.label(),
                series.unit(),
                FigureKind.AVERAGE,
                average,
                values.size(),
                direction(change, average, STEADY_AVERAGE),
                change));
    }

    private static double mean(Stream<DailyValue> values) {
        return values.mapToDouble(DailyValue::value).average().orElse(Double.NaN);
    }

    private static Direction direction(double change, double figure, double steady) {
        if (Math.abs(change) <= Math.abs(figure) * steady) {
            return Direction.STEADY;
        }
        return change > 0 ? Direction.UP : Direction.DOWN;
    }
}
