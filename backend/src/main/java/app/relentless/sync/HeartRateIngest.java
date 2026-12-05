package app.relentless.sync;

import app.relentless.settings.SettingsService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** A sync batch's heart rate: each day's summary, its resting rate, and raw samples (FR-DEV-03). */
@Component
class HeartRateIngest {

    private final HrDailyRepository heartRateDays;
    private final HrSamples heartRateSamples;
    private final SettingsService settings;

    HeartRateIngest(HrDailyRepository heartRateDays, HrSamples heartRateSamples, SettingsService settings) {
        this.heartRateDays = heartRateDays;
        this.heartRateSamples = heartRateSamples;
        this.settings = settings;
    }

    void day(SyncBatch batch, SyncApi.HeartRateDay summary) {
        if (batch.enabled("heartRate", StoredAs.HEART_RATE) == null) {
            batch.skipped++;
            return;
        }
        HrDaily day = day(batch, summary.date());
        boolean isNew = day.isNew();
        day.setSummary(
                summary.minBpm() == null ? null : summary.minBpm().shortValue(),
                summary.avgBpm() == null
                        ? null
                        : BigDecimal.valueOf(summary.avgBpm()).setScale(1, RoundingMode.HALF_UP),
                summary.maxBpm() == null ? null : summary.maxBpm().shortValue(),
                summary.samples(),
                summary.lastSampleAt());
        heartRateDays.save(day);
        if (isNew) {
            batch.created++;
        } else {
            batch.updated++;
        }
    }

    /** A resting heart rate reading, kept on its day. */
    void resting(SyncBatch batch, Instant at, double bpm) {
        HrDaily day = day(batch, LocalDate.ofInstant(at, batch.zone));
        day.setRestingBpm((short) Math.round(bpm));
        heartRateDays.save(day);
    }

    private HrDaily day(SyncBatch batch, LocalDate date) {
        return heartRateDays.findByUserIdAndDate(batch.userId, date).orElseGet(() -> new HrDaily(batch.userId, date));
    }

    /** Keeps raw samples only for sync.hrRawRetentionDays, and sweeps older ones out on every sync. */
    void samples(SyncBatch batch, List<SyncApi.HeartRateSample> samples) {
        if (batch.enabled("heartRate", StoredAs.HEART_RATE) == null) {
            batch.skipped += samples.isEmpty() ? 0 : 1;
            return;
        }
        int retentionDays =
                settings.value(batch.userId, "sync.hrRawRetentionDays").asInt();
        Instant keepFrom = batch.now.minus(Duration.ofDays(retentionDays));
        List<HrSamples.Sample> kept = samples.stream()
                .filter(sample -> retentionDays > 0 && !sample.at().isBefore(keepFrom))
                .map(sample -> new HrSamples.Sample(sample.at(), sample.bpm()))
                .collect(Collectors.toMap(HrSamples.Sample::at, s -> s, (a, b) -> b, LinkedHashMap::new))
                .values()
                .stream()
                .toList();
        if (!kept.isEmpty()) {
            heartRateSamples.upsert(batch.userId, kept);
        }
        if (retentionDays > 0) {
            heartRateSamples.deleteBefore(batch.userId, keepFrom);
        } else {
            heartRateSamples.deleteAll(batch.userId);
        }
    }
}
