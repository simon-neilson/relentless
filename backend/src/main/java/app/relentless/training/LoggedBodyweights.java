package app.relentless.training;

import app.relentless.engine.DayResult;
import app.relentless.stats.SnapshotLoader;
import app.relentless.stats.source.DailyEntries;
import app.relentless.stats.source.MeasurementReading;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The bodyweight for bodyweight-based sets (FR-TRN-22): the day's weigh-in from logged
 * measurements, else the engine's trend weight (SPEC §5.3). With {@code trend}, only the trend.
 */
@Component
class LoggedBodyweights implements Bodyweights {

    static final String WEIGHT = "weight";
    static final String TREND = "trend";

    private final DailyEntries entries;
    private final SnapshotLoader snapshots;

    LoggedBodyweights(DailyEntries entries, SnapshotLoader snapshots) {
        this.entries = entries;
        this.snapshots = snapshots;
    }

    @Override
    public Optional<BigDecimal> on(UUID userId, LocalDate date, String source) {
        if (!TREND.equals(source)) {
            Optional<BigDecimal> weighIn = entries.measurements(userId, WEIGHT, date, date).stream()
                    .max(Comparator.comparing(
                            MeasurementReading::occurredAt, Comparator.nullsFirst(Comparator.naturalOrder())))
                    .map(reading -> kg(reading.value()));
            if (weighIn.isPresent()) {
                return weighIn;
            }
        }
        NavigableMap<LocalDate, DayResult> days =
                snapshots.load(userId).timeline().days();
        for (Map.Entry<LocalDate, DayResult> day = days.floorEntry(date);
                day != null;
                day = days.lowerEntry(day.getKey())) {
            if (day.getValue().trendWeight() != null) {
                return Optional.of(kg(day.getValue().trendWeight()));
            }
        }
        return Optional.empty();
    }

    private static BigDecimal kg(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP);
    }
}
