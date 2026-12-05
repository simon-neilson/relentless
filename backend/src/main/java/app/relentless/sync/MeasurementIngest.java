package app.relentless.sync;

import app.relentless.settings.SettingsService;
import app.relentless.sync.SyncApi.MeasurementRecord;
import app.relentless.sync.SyncBatch.BmrReading;
import app.relentless.sync.seams.DeviceMeasurement;
import app.relentless.sync.seams.DeviceProvenance;
import app.relentless.sync.seams.EntryReader;
import app.relentless.sync.seams.LoggedMeasurement;
import java.time.Duration;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * A sync batch's measurements (FR-DEV-06): one that matches a reading logged by hand merges with it
 * ({@link OverlapRules#sameReading}); the rest are weighed against other apps' readings ({@link
 * ReadingContest}, settled by {@link RecordContests}).
 */
@Component
class MeasurementIngest {

    private static final String RESTING_HR_TYPE = "restingHeartRate";

    private final ExternalRefRepository refs;
    private final EntryReader entryReader;
    private final HeartRateIngest heartRate;
    private final SettingsService settings;

    MeasurementIngest(
            ExternalRefRepository refs, EntryReader entryReader, HeartRateIngest heartRate, SettingsService settings) {
        this.refs = refs;
        this.entryReader = entryReader;
        this.heartRate = heartRate;
        this.settings = settings;
    }

    void take(SyncBatch batch, MeasurementRecord record) {
        if (OwnRecords.isOwn(record.dataOrigin())) {
            batch.skipped++; // Relentless wrote it: never read back (FR-DEV-13).
            return;
        }
        DataType type = batch.enabled(record.recordType(), StoredAs.MEASUREMENT);
        if (type == null) {
            batch.skipped++;
            return;
        }
        if (type.key().equals(BmrInForce.BMR_TYPE)) {
            batch.bmrReadings.add(new BmrReading(record.at(), record.value()));
        }
        if (type.key().equals(RESTING_HR_TYPE)) {
            heartRate.resting(batch, record.at(), record.value());
        }
        Optional<ExternalRef> existing = batch.findRef(record.externalId());
        if (existing.isPresent() && existing.get().getVersion().equals(record.version())) {
            batch.unchanged++;
            return;
        }
        DeviceMeasurement reading = new DeviceMeasurement(
                record.externalId(),
                type.measurementType(),
                record.at(),
                record.value(),
                record.value2(),
                new DeviceProvenance(record.dataOrigin(), record.device()));
        ExternalRef ref = existing.orElseGet(
                () -> new ExternalRef(batch.userId, batch.hub.id(), type.key(), record.externalId()));
        @Nullable RefLink before = existing.map(ExternalRef::getLink).orElse(null);
        if (before == RefLink.OWN) {
            // It counted: weighed again against the other apps' readings around it.
            batch.readings.enter(ref, before, reading, record.version());
            return;
        }
        // New, merged before or outranked: merge (again) if a reading logged by hand matches.
        UUID mergedBefore = before == RefLink.MERGED ? ref.getEntityId() : null;
        Optional<LoggedMeasurement> match = mergeCandidate(batch, type, reading, mergedBefore);
        if (match.isPresent()) {
            batch.mergedInto.add(match.get().id());
            ref.point(
                    SyncIngestService.MEASUREMENT,
                    match.get().id(),
                    RefLink.MERGED,
                    record.version(),
                    record.at(),
                    record.at(),
                    record.dataOrigin(),
                    record.device());
            refs.save(ref);
            if (before == RefLink.OUTRANKED) {
                // Where it was weighed against other apps' readings, it's gone.
                batch.readings.vacate(ref.getRecordType(), record.at());
            }
            batch.merged++;
            return;
        }
        batch.readings.enter(ref, before, reading, record.version());
    }

    /**
     * A measurement logged by hand that this reading is the same as (FR-DEV-06): the same type, a
     * value within the type's tolerance and within sync.measurementMergeMinutes; the closest in time
     * of those not already merged with another reading.
     *
     * @param mergedBefore the one this reading was merged with before, which it may keep
     */
    private Optional<LoggedMeasurement> mergeCandidate(
            SyncBatch batch, DataType type, DeviceMeasurement reading, @Nullable UUID mergedBefore) {
        Double tolerance = type.mergeTolerance();
        if (tolerance == null) {
            return Optional.empty();
        }
        Duration window = mergeWindow(batch);
        List<LoggedMeasurement> candidates = entryReader
                .loggedMeasurements(
                        batch.userId,
                        type.measurementType(),
                        reading.at().minus(window),
                        reading.at().plus(window))
                .stream()
                .filter(logged -> OverlapRules.sameReading(
                        tolerance,
                        window,
                        logged.at(),
                        logged.value(),
                        logged.value2(),
                        reading.at(),
                        reading.value(),
                        reading.value2()))
                .toList();
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        Set<UUID> taken = refs
                .findByUserIdAndEntityIdInAndLink(
                        batch.userId,
                        candidates.stream().map(LoggedMeasurement::id).toList(),
                        RefLink.MERGED)
                .stream()
                .map(ExternalRef::getEntityId)
                .filter(id -> !id.equals(mergedBefore))
                .collect(Collectors.toCollection(HashSet::new));
        taken.addAll(batch.mergedInto);
        return candidates.stream()
                .filter(logged -> !taken.contains(logged.id()))
                .min(Comparator.comparing(
                        logged -> Duration.between(logged.at(), reading.at()).abs()));
    }

    /** How close in time a reading must be to one logged by hand to be the same reading. */
    private Duration mergeWindow(SyncBatch batch) {
        Duration window = batch.mergeWindow;
        if (window == null) {
            window = Duration.ofMinutes(
                    settings.value(batch.userId, "sync.measurementMergeMinutes").asInt());
            batch.mergeWindow = window;
        }
        return window;
    }
}
