package app.relentless.stats;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.settings.SettingsService;
import app.relentless.stats.source.DailyValue;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Your normal (FR-TRD-13): for a metric with data on at least {@code stats.normalMinDays} of the
 * {@code stats.normalDays} days before the shown day, the middle half of the person's own daily
 * figures over those days, the 25th to 75th percentile. Being outside it isn't a fault, so it
 * carries no verdict; a goal's side of it is the app's to read.
 */
@Service
public class YourNormal {

    /** The most metrics one call reads. */
    static final int MAX_METRICS = 20;

    /**
     * The middle half of a run of daily figures.
     *
     * @param days how many days with data it was worked out from
     */
    public record Band(double low, double high, double median, int days) {}

    private final RowLevelSecurity rowLevelSecurity;
    private final SnapshotLoader loader;
    private final Metrics metrics;
    private final SettingsService settings;

    YourNormal(RowLevelSecurity rowLevelSecurity, SnapshotLoader loader, Metrics metrics, SettingsService settings) {
        this.rowLevelSecurity = rowLevelSecurity;
        this.loader = loader;
        this.metrics = metrics;
        this.settings = settings;
    }

    /** The middle half of [values], or empty with fewer than [minDays] of them. */
    public static Optional<Band> of(List<Double> values, int minDays) {
        if (values.isEmpty() || values.size() < minDays) {
            return Optional.empty();
        }
        List<Double> sorted = values.stream().sorted().toList();
        return Optional.of(
                new Band(percentile(sorted, 0.25), percentile(sorted, 0.75), percentile(sorted, 0.5), sorted.size()));
    }

    /** The share-th percentile of an ascending list, read between its neighbours. */
    public static double percentile(List<Double> sorted, double share) {
        double at = share * (sorted.size() - 1);
        int lo = (int) Math.floor(at);
        int hi = (int) Math.ceil(at);
        return sorted.get(lo) + (sorted.get(hi) - sorted.get(lo)) * (at - lo);
    }

    /** The person's normal for each metric asked for that has one, in the order asked for. */
    @Transactional(readOnly = true)
    public StatsApi.MetricNormals normals(UUID userId, LocalDate date, List<String> wanted) {
        rowLevelSecurity.bindUser(userId);
        int days = settings.value(userId, "stats.normalDays").asInt();
        int minDays = settings.value(userId, "stats.normalMinDays").asInt();
        return normals(loader.load(userId), date, wanted, days, minDays);
    }

    StatsApi.MetricNormals normals(Snapshot snapshot, LocalDate date, List<String> wanted, int days, int minDays) {
        List<StatsApi.MetricNormal> found = new ArrayList<>();
        for (String metric : wanted.stream().distinct().limit(MAX_METRICS).toList()) {
            if (!Metrics.isKnown(metric, snapshot)) {
                continue;
            }
            normal(metric, snapshot, date, days, minDays).ifPresent(found::add);
        }
        return new StatsApi.MetricNormals(date, found);
    }

    private Optional<StatsApi.MetricNormal> normal(
            String metric, Snapshot snapshot, LocalDate date, int days, int minDays) {
        // The days before the shown day, so a day part-way through doesn't move its own normal.
        LocalDate from = date.minusDays(days);
        MetricSeries series = metrics.series(metric, snapshot, from, date);
        if (!series.available()) {
            return Optional.empty();
        }
        List<Double> before = new ArrayList<>();
        Double shown = null;
        for (DailyValue v : series.values()) {
            if (v.date().equals(date)) {
                shown = v.value();
            } else if (!v.partial() && !v.date().isBefore(from) && v.date().isBefore(date)) {
                before.add(v.value());
            }
        }
        Optional<Band> band = of(before, minDays);
        if (band.isEmpty()) {
            return Optional.empty();
        }
        double lowest = before.stream().mapToDouble(Double::doubleValue).min().orElseThrow();
        double highest = before.stream().mapToDouble(Double::doubleValue).max().orElseThrow();
        if (shown != null) {
            lowest = Math.min(lowest, shown);
            highest = Math.max(highest, shown);
        }
        Band b = band.get();
        return Optional.of(new StatsApi.MetricNormal(
                metric,
                series.label(),
                series.unit(),
                round(b.low()),
                round(b.high()),
                round(b.median()),
                b.days(),
                shown == null ? null : round(shown),
                round(lowest),
                round(highest)));
    }

    private static double round(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
