package app.relentless.stats;

import app.relentless.stats.source.DailyValue;
import java.util.Arrays;
import java.util.List;

/** How a metric's daily values become one figure (SPEC §5.5). */
public enum Aggregation {
    SUM("sum"),
    MEAN("mean"),
    MEDIAN("median"),
    MIN("min"),
    MAX("max"),
    COUNT("count"),
    FIRST("first"),
    LAST("last"),
    DELTA("delta"),
    /** A sum divided by the number of weeks in the window. */
    PER_WEEK("perWeek"),
    /** The least-squares change per week. */
    SLOPE("slope");

    private final String key;

    Aggregation(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }

    public static Aggregation parse(String key) {
        return Arrays.stream(values())
                .filter(a -> a.key.equals(key))
                .findFirst()
                .orElseThrow(() -> new InvalidWindowException("Unknown aggregation " + key + "; use one of "
                        + Arrays.stream(values()).map(Aggregation::key).toList()));
    }

    /**
     * The figure, or null when there are no values (never zero for missing data). {@code delta} and
     * {@code slope} need at least two values.
     *
     * @param values in date order, complete days only
     */
    public Double apply(List<DailyValue> values, ResolvedWindow window) {
        if (values.isEmpty()) {
            return null;
        }
        double[] v = values.stream().mapToDouble(DailyValue::value).toArray();
        return switch (this) {
            case SUM -> Arrays.stream(v).sum();
            case MEAN -> Arrays.stream(v).average().orElseThrow();
            case MEDIAN -> median(v);
            case MIN -> Arrays.stream(v).min().orElseThrow();
            case MAX -> Arrays.stream(v).max().orElseThrow();
            case COUNT -> (double) v.length;
            case FIRST -> v[0];
            case LAST -> v[v.length - 1];
            case DELTA -> v.length < 2 ? null : v[v.length - 1] - v[0];
            case PER_WEEK -> Arrays.stream(v).sum() / (window.days() / 7.0);
            case SLOPE -> slopePerWeek(values, window);
        };
    }

    private static double median(double[] values) {
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        int mid = sorted.length / 2;
        return sorted.length % 2 == 1 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2;
    }

    private static Double slopePerWeek(List<DailyValue> values, ResolvedWindow window) {
        if (values.size() < 2) {
            return null;
        }
        double n = values.size();
        double sx = 0;
        double sy = 0;
        double sxx = 0;
        double sxy = 0;
        for (DailyValue value : values) {
            double x = window.from().until(value.date(), java.time.temporal.ChronoUnit.DAYS);
            sx += x;
            sy += value.value();
            sxx += x * x;
            sxy += x * value.value();
        }
        double denominator = n * sxx - sx * sx;
        if (denominator == 0) {
            return null;
        }
        return (n * sxy - sx * sy) / denominator * 7;
    }
}
