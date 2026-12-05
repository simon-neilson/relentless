package app.relentless.sync;

import app.relentless.sync.SyncBatch.BmrReading;
import app.relentless.sync.seams.EntryReader;
import app.relentless.sync.seams.EstimatedBmr;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.Optional;
import java.util.OptionalDouble;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Works out active calories with the basal metabolic rate in force ({@link ActiveEnergy}): a BMR
 * record from this batch or stored before, else the estimate for the day.
 */
@Component
class BmrInForce {

    static final String BMR_TYPE = "basalMetabolicRate";

    private final HealthConnectTypes types;
    private final EntryReader entryReader;
    private final EstimatedBmr estimatedBmr;

    BmrInForce(HealthConnectTypes types, EntryReader entryReader, EstimatedBmr estimatedBmr) {
        this.types = types;
        this.entryReader = entryReader;
        this.estimatedBmr = estimatedBmr;
    }

    /**
     * @param bmrAt the time whose BMR record counts: the latest at or before it
     * @param date the day whose estimate counts when there's no record
     */
    ActiveEnergy.Result work(
            SyncBatch batch,
            @Nullable Double activeKcal,
            @Nullable Double totalKcal,
            Instant bmrAt,
            LocalDate date,
            Duration length) {
        OptionalDouble bmrRecord = latest(batch, bmrAt);
        return ActiveEnergy.work(
                activeKcal,
                totalKcal,
                bmrRecord,
                bmrRecord.isPresent() ? OptionalDouble.empty() : estimatedBmr.kcalPerDay(batch.userId, date),
                length);
    }

    /** The basal metabolic rate in force at a time: from this batch, or stored before. */
    private OptionalDouble latest(SyncBatch batch, Instant atOrBefore) {
        if (batch.enabled(BMR_TYPE, StoredAs.MEASUREMENT) == null) {
            return OptionalDouble.empty();
        }
        Optional<BmrReading> inBatch = batch.bmrReadings.stream()
                .filter(reading -> !reading.at().isAfter(atOrBefore))
                .max(Comparator.comparing(BmrReading::at));
        if (inBatch.isPresent()) {
            return OptionalDouble.of(inBatch.get().kcalPerDay());
        }
        String measurementType = types.find(BMR_TYPE).orElseThrow().measurementType();
        return entryReader.latestDeviceValue(batch.userId, measurementType, atOrBefore);
    }
}
