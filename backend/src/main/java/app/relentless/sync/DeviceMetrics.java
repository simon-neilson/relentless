package app.relentless.sync;

import app.relentless.engine.Provenance;
import app.relentless.engine.ProvenanceMix;
import app.relentless.stats.source.DailyValue;
import app.relentless.stats.source.MetricInfo;
import app.relentless.stats.source.MetricProvider;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Heart rate and sleep from Health Connect as stats metrics (SPEC §5.5), for the sleep and heart-rate
 * charts (FR-TRD-02) and the coach's {@code get_stats}. They're the daily summaries the app shows
 * ({@link DeviceSummaryService#dailyBound}), so a type that's turned off has no values.
 *
 * <p>Sleep is the sleep that ended that day: {@code sleep.duration} is the time asleep and {@code
 * sleep.inBed} the time in bed, in hours; the stages are in minutes, and missing when the watch
 * recorded none.
 */
@Component
class DeviceMetrics implements MetricProvider {

    private record Metric(MetricInfo info, Function<SyncApi.DeviceDailySummary, Double> read, boolean wholeOnArrival) {}

    private static final Map<String, Metric> METRICS = Map.of(
            "heart.min", heart("Lowest heart rate", h -> number(h.minBpm())),
            "heart.avg", heart("Average heart rate", SyncApi.HeartRateSummary::avgBpm),
            "heart.max", heart("Highest heart rate", h -> number(h.maxBpm())),
            "heart.resting", heart("Resting heart rate", h -> number(h.restingBpm())),
            "sleep.duration", sleep("Sleep", "h", s -> s.asleepMinutes() / 60.0),
            "sleep.inBed", sleep("Time in bed", "h", s -> s.inBedMinutes() / 60.0),
            "sleep.deep", sleep("Deep sleep", "min", s -> number(s.deepMinutes())),
            "sleep.light", sleep("Light sleep", "min", s -> number(s.lightMinutes())),
            "sleep.rem", sleep("REM sleep", "min", s -> number(s.remMinutes())),
            "sleep.awake", sleep("Awake", "min", s -> number(s.awakeMinutes())));

    private final DeviceSummaryService summaries;

    DeviceMetrics(DeviceSummaryService summaries) {
        this.summaries = summaries;
    }

    @Override
    public boolean supports(String metric) {
        return METRICS.containsKey(metric);
    }

    @Override
    public MetricInfo info(String metric) {
        return METRICS.get(metric).info();
    }

    /** A night's sleep arrives whole once it ends; heart rate keeps coming through the day. */
    @Override
    public boolean wholeOnArrival(String metric) {
        return METRICS.get(metric).wholeOnArrival();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<DailyValue> daily(UUID userId, String metric, LocalDate from, LocalDate to) {
        Metric wanted = METRICS.get(metric);
        List<DailyValue> values = new ArrayList<>();
        // The summaries come at most a year at a time.
        for (LocalDate start = from; !start.isAfter(to); start = start.plusDays(DeviceSummaryService.MAX_DAYS + 1)) {
            LocalDate end = start.plusDays(DeviceSummaryService.MAX_DAYS);
            if (end.isAfter(to)) {
                end = to;
            }
            for (SyncApi.DeviceDailySummary day :
                    summaries.dailyBound(userId, start, end, false).days()) {
                Double value = wanted.read().apply(day);
                if (value != null) {
                    values.add(
                            new DailyValue(day.date(), value, ProvenanceMix.of(Provenance.PRECISE, 1), false, false));
                }
            }
        }
        return values;
    }

    private static Metric heart(String label, Function<SyncApi.HeartRateSummary, Double> read) {
        return new Metric(
                new MetricInfo(label, "bpm", false),
                day -> day.heartRate() == null ? null : read.apply(day.heartRate()),
                false);
    }

    private static Metric sleep(String label, String unit, Function<SyncApi.SleepSummary, Double> read) {
        return new Metric(
                new MetricInfo(label, unit, false), day -> day.sleep() == null ? null : read.apply(day.sleep()), true);
    }

    private static Double number(Integer value) {
        return value == null ? null : value.doubleValue();
    }
}
