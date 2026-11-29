package app.relentless.sync;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.settings.SettingsService;
import app.relentless.sync.SyncApi.DayTotals;
import app.relentless.sync.SyncApi.ExerciseRecord;
import app.relentless.sync.SyncApi.MeasurementRecord;
import app.relentless.sync.SyncApi.SleepRecord;
import app.relentless.sync.seams.DeviceDay;
import app.relentless.sync.seams.DeviceEntryWriter;
import app.relentless.sync.seams.DeviceExercise;
import app.relentless.sync.seams.DeviceMeasurement;
import app.relentless.sync.seams.DeviceProvenance;
import app.relentless.sync.seams.EntryKind;
import app.relentless.sync.seams.EntryReader;
import app.relentless.sync.seams.EstimatedBmr;
import app.relentless.sync.seams.LoggedMeasurement;
import app.relentless.sync.seams.LoggedWorkout;
import app.relentless.sync.seams.SyncChangesets;
import app.relentless.sync.seams.WorkoutSessions;
import app.relentless.user.ProfileService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Takes in batches of Health Connect records from the phone (FR-DEV-03 to FR-DEV-06).
 *
 * <ul>
 *   <li><b>Dedupe.</b> Every record is matched on its Health Connect id in {@code external_ref}. One
 *       whose version hasn't changed is skipped; a changed one updates what it became in place,
 *       keeping its id, so overrides that point at it survive (FR-HIST-04); a deleted one deletes it.
 *       Daily totals have no record id, so their key is the type and date.
 *   <li><b>Steps and other daily totals</b> come from Health Connect's aggregates, which remove the
 *       overlap between apps; raw records are never added up.
 *   <li><b>Active calories</b> are total minus basal where no app shares them ({@link ActiveEnergy}).
 *   <li><b>Exercise</b> that overlaps a workout logged in the app attaches to it ({@link
 *       OverlapRules#sameSession}).
 *   <li><b>Measurements</b> that match one logged by hand merge with it ({@link
 *       OverlapRules#sameReading}).
 * </ul>
 *
 * <p>A batch is one transaction and one changeset with origin sync. Types that become entries wait
 * for a later sync while entries aren't available ({@link DeviceEntryWriter#available()}): their
 * changes tokens aren't kept, so the phone reads them again.
 */
@Service
public class SyncIngestService {

    static final String ENTRIES_UNAVAILABLE = "entries_unavailable";
    private static final String CHANGESET_DESCRIPTION = "Health Connect sync";
    private static final String BMR_TYPE = "basalMetabolicRate";
    private static final String RESTING_HR_TYPE = "restingHeartRate";

    private final HealthConnectTypes types;
    private final ExternalRefRepository refs;
    private final SleepSessionRepository sleeps;
    private final HrDailyRepository heartRateDays;
    private final HrSamples heartRateSamples;
    private final HealthSyncStateRepository states;
    private final DeviceEntryWriter entries;
    private final EntryReader entryReader;
    private final SyncChangesets changesets;
    private final WorkoutSessions workouts;
    private final EstimatedBmr estimatedBmr;
    private final SettingsService settings;
    private final ConsentService consents;
    private final ProfileService profiles;
    private final RowLevelSecurity rowLevelSecurity;
    private final JsonMapper json;
    private final Clock clock;

    SyncIngestService(
            HealthConnectTypes types,
            ExternalRefRepository refs,
            SleepSessionRepository sleeps,
            HrDailyRepository heartRateDays,
            HrSamples heartRateSamples,
            HealthSyncStateRepository states,
            DeviceEntryWriter entries,
            EntryReader entryReader,
            SyncChangesets changesets,
            WorkoutSessions workouts,
            EstimatedBmr estimatedBmr,
            SettingsService settings,
            ConsentService consents,
            ProfileService profiles,
            RowLevelSecurity rowLevelSecurity,
            JsonMapper json,
            Clock clock) {
        this.types = types;
        this.refs = refs;
        this.sleeps = sleeps;
        this.heartRateDays = heartRateDays;
        this.heartRateSamples = heartRateSamples;
        this.states = states;
        this.entries = entries;
        this.entryReader = entryReader;
        this.changesets = changesets;
        this.workouts = workouts;
        this.estimatedBmr = estimatedBmr;
        this.settings = settings;
        this.consents = consents;
        this.profiles = profiles;
        this.rowLevelSecurity = rowLevelSecurity;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    public SyncApi.SyncBatchResponse ingest(UUID userId, SyncApi.SyncBatchRequest request) {
        rowLevelSecurity.bindUser(userId);
        if (!consents.isCurrent(userId, ConsentKind.HEALTH_DATA)) {
            throw problem(HttpStatus.FORBIDDEN, "Agree to storing your health information first.");
        }
        Batch batch = new Batch(
                userId,
                ZoneId.of(profiles.get(userId).timezone()),
                SyncStatusService.enabledKeys(types, states.findByUserId(userId)),
                clock.instant());

        // Measurements first: a day's active calories use the basal metabolic rate in force.
        request.measurementsOrEmpty().forEach(record -> measurement(batch, record));
        request.daysOrEmpty().forEach(day -> day(batch, day));
        request.exercisesOrEmpty().forEach(record -> exercise(batch, record));
        request.sleepOrEmpty().forEach(record -> sleep(batch, record));
        request.heartRateDaysOrEmpty().forEach(day -> heartRateDay(batch, day));
        heartRateSamples(batch, request.heartRateSamplesOrEmpty());
        request.deletionsOrEmpty().forEach(deletion -> delete(batch, deletion.externalId()));
        report(batch, request.typesOrEmpty());

        refs.flush();
        return new SyncApi.SyncBatchResponse(
                batch.created,
                batch.updated,
                batch.unchanged,
                batch.deleted,
                batch.merged,
                batch.attached,
                batch.skipped,
                List.copyOf(batch.deferred));
    }

    // --- Measurements ---

    private void measurement(Batch batch, MeasurementRecord record) {
        DataType type = batch.enabled(record.recordType(), StoredAs.MEASUREMENT);
        if (type == null) {
            batch.skipped++;
            return;
        }
        if (!entries.available()) {
            batch.defer(type);
            return;
        }
        Optional<ExternalRef> existing = findRef(batch.userId, record.externalId());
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

        ExternalRef ref = existing.orElseGet(() -> new ExternalRef(batch.userId, type.key(), record.externalId()));
        UUID entityId;
        RefLink link;
        if (existing.isPresent() && ref.getLink() == RefLink.OWN) {
            entityId = entries.saveMeasurement(batch.userId, batch.changeset(), reading, ref.getEntityId());
            link = RefLink.OWN;
            batch.updated++;
        } else {
            // New, or merged before: merge (again) if a reading logged by hand matches.
            UUID keepMerged = existing.map(ExternalRef::getEntityId).orElse(null);
            Optional<LoggedMeasurement> match = mergeCandidate(batch, type, reading, keepMerged);
            if (match.isPresent()) {
                entityId = match.get().id();
                link = RefLink.MERGED;
                batch.merged++;
            } else {
                entityId = entries.saveMeasurement(batch.userId, batch.changeset(), reading, null);
                link = RefLink.OWN;
                if (existing.isPresent()) {
                    batch.updated++;
                } else {
                    batch.created++;
                }
            }
        }
        ref.point(
                "measurement",
                entityId,
                link,
                record.version(),
                record.at(),
                record.at(),
                record.dataOrigin(),
                record.device());
        refs.save(ref);

        if (type.key().equals(RESTING_HR_TYPE)) {
            HrDaily day = heartRateDay(batch, LocalDate.ofInstant(record.at(), batch.zone));
            day.setRestingBpm((short) Math.round(record.value()));
            heartRateDays.save(day);
        }
    }

    /**
     * A measurement logged by hand that this reading is the same as (FR-DEV-06): the same type, a
     * value within the type's tolerance and within sync.measurementMergeMinutes; the closest in time
     * of those not already merged with another reading.
     *
     * @param mergedBefore the one this reading was merged with before, which it may keep
     */
    private Optional<LoggedMeasurement> mergeCandidate(
            Batch batch, DataType type, DeviceMeasurement reading, @Nullable UUID mergedBefore) {
        Double tolerance = type.mergeTolerance();
        if (tolerance == null) {
            return Optional.empty();
        }
        Duration window = Duration.ofMinutes(
                settings.value(batch.userId, "sync.measurementMergeMinutes").asInt());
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
                .collect(Collectors.toSet());
        return candidates.stream()
                .filter(logged -> !taken.contains(logged.id()))
                .min(Comparator.comparing(
                        logged -> Duration.between(logged.at(), reading.at()).abs()));
    }

    // --- Daily totals ---

    private void day(Batch batch, DayTotals totals) {
        Map<String, Number> values = new LinkedHashMap<>();
        values.put("steps", totals.steps());
        values.put("totalCalories", totals.totalKcal());
        values.put("activeCalories", totals.activeKcal());
        values.put("distance", totals.distanceM());
        values.put("floors", totals.floors());

        Map<String, Number> present = new LinkedHashMap<>();
        values.forEach((key, value) -> {
            if (value == null) {
                return;
            }
            if (batch.enabled(key, StoredAs.DAILY_ACTIVITY) == null) {
                batch.skipped++;
            } else {
                present.put(key, value);
            }
        });
        if (!entries.available()) {
            present.keySet().forEach(key -> batch.defer(types.find(key).orElseThrow()));
            return;
        }

        Instant dayStart = totals.date().atStartOfDay(batch.zone).toInstant();
        Instant dayEnd = totals.date().plusDays(1).atStartOfDay(batch.zone).toInstant();
        Instant until = totals.asOf().isBefore(dayEnd) ? totals.asOf() : dayEnd;
        Map<String, String> ids = new LinkedHashMap<>();
        values.keySet().forEach(key -> ids.put(key, key + ":" + totals.date()));
        Map<String, ExternalRef> existing =
                refs
                        .findByUserIdAndSourceAndExternalIdIn(batch.userId, ExternalRef.HEALTH_CONNECT, ids.values())
                        .stream()
                        .collect(Collectors.toMap(ExternalRef::getRecordType, ref -> ref));
        if (present.isEmpty() && existing.isEmpty()) {
            return;
        }

        Double fromRecords = (Double) present.get("activeCalories");
        Double totalKcal = (Double) present.get("totalCalories");
        OptionalDouble bmrRecord = latestBmr(batch, until);
        ActiveEnergy.Result active = ActiveEnergy.work(
                fromRecords,
                totalKcal,
                bmrRecord,
                bmrRecord.isPresent() ? OptionalDouble.empty() : estimatedBmr.kcalPerDay(batch.userId, totals.date()),
                Duration.between(dayStart, until));

        // A total's version is its value; total calories also carry what active was worked out
        // from, so a new BMR record works the day out again.
        Map<String, String> versions = new LinkedHashMap<>();
        present.forEach((key, value) -> versions.put(key, value.toString()));
        if (versions.containsKey("totalCalories")) {
            versions.put("totalCalories", versions.get("totalCalories") + "|" + active.method() + "|" + active.kcal());
        }
        boolean unchanged = existing.keySet().equals(versions.keySet())
                && versions.entrySet().stream()
                        .allMatch(e -> existing.get(e.getKey()).getVersion().equals(e.getValue()));
        if (unchanged) {
            batch.unchanged++;
            return;
        }

        UUID existingId = existing.values().stream()
                .map(ExternalRef::getEntityId)
                .findFirst()
                .orElse(null);
        String origins = totals.dataOrigins() == null || totals.dataOrigins().isEmpty()
                ? null
                : String.join(",", totals.dataOrigins());
        DeviceDay day = new DeviceDay(
                totals.date(),
                (Integer) present.get("steps"),
                present.containsKey("steps") ? totals.stepsByHour() : null,
                totalKcal,
                active.kcal(),
                active.method(),
                (Double) present.get("distance"),
                (Double) present.get("floors"),
                totals.asOf(),
                new DeviceProvenance(origins, null));
        UUID entityId = entries.saveDay(batch.userId, batch.changeset(), day, existingId);
        if (existingId == null) {
            batch.created++;
        } else {
            batch.updated++;
        }
        versions.forEach((key, version) -> {
            ExternalRef ref = existing.getOrDefault(key, new ExternalRef(batch.userId, key, ids.get(key)));
            ref.point("activity_entry", entityId, RefLink.OWN, version, dayStart, until, origins, null);
            refs.save(ref);
        });
        existing.forEach((key, ref) -> {
            if (!versions.containsKey(key)) {
                refs.delete(ref);
            }
        });
    }

    private OptionalDouble latestBmr(Batch batch, Instant atOrBefore) {
        if (batch.enabled(BMR_TYPE, StoredAs.MEASUREMENT) == null) {
            return OptionalDouble.empty();
        }
        String measurementType = types.find(BMR_TYPE).orElseThrow().measurementType();
        return entryReader.latestDeviceValue(batch.userId, measurementType, atOrBefore);
    }

    // --- Exercise ---

    private void exercise(Batch batch, ExerciseRecord record) {
        DataType type = batch.enabled("exercise", StoredAs.EXERCISE);
        if (type == null) {
            batch.skipped++;
            return;
        }
        requireOrder(record.startAt(), record.endAt());
        if (!entries.available()) {
            batch.defer(type);
            return;
        }
        Optional<ExternalRef> existing = findRef(batch.userId, record.externalId());
        if (existing.isPresent() && existing.get().getVersion().equals(record.version())) {
            batch.unchanged++;
            return;
        }
        Duration length = Duration.between(record.startAt(), record.endAt());
        OptionalDouble bmrRecord = latestBmr(batch, record.startAt());
        ActiveEnergy.Result active = ActiveEnergy.work(
                record.activeKcal(),
                record.totalKcal(),
                bmrRecord,
                bmrRecord.isPresent()
                        ? OptionalDouble.empty()
                        : estimatedBmr.kcalPerDay(batch.userId, LocalDate.ofInstant(record.startAt(), batch.zone)),
                length);
        DeviceExercise exercise = new DeviceExercise(
                record.externalId(),
                record.startAt(),
                record.endAt(),
                record.exerciseType(),
                record.title(),
                record.totalKcal(),
                active.kcal(),
                active.method(),
                record.distanceM(),
                record.minHeartRate(),
                record.avgHeartRate(),
                record.maxHeartRate(),
                new DeviceProvenance(record.dataOrigin(), record.device()));

        ExternalRef ref = existing.orElseGet(() -> new ExternalRef(batch.userId, type.key(), record.externalId()));
        String entityType;
        UUID entityId;
        RefLink link;
        if (existing.isPresent() && ref.getLink() == RefLink.ATTACHED) {
            workouts.attach(batch.userId, ref.getEntityId(), exercise);
            entityType = ref.getEntityType();
            entityId = ref.getEntityId();
            link = RefLink.ATTACHED;
            batch.updated++;
        } else {
            Optional<LoggedWorkout> workout =
                    workouts.overlapping(batch.userId, record.startAt(), record.endAt()).stream()
                            .filter(w -> OverlapRules.sameSession(
                                    w.startedAt(), w.endedAt(), record.startAt(), record.endAt()))
                            .findFirst();
            if (workout.isPresent()) {
                // A workout logged since: the watch's figures go on it instead of a second activity.
                if (existing.isPresent()) {
                    entries.delete(batch.userId, batch.changeset(), EntryKind.ACTIVITY, ref.getEntityId());
                }
                workouts.attach(batch.userId, workout.get().id(), exercise);
                entityType = "workout_session";
                entityId = workout.get().id();
                link = RefLink.ATTACHED;
                batch.attached++;
            } else {
                entityId = entries.saveExercise(
                        batch.userId,
                        batch.changeset(),
                        exercise,
                        existing.map(ExternalRef::getEntityId).orElse(null));
                entityType = "activity_entry";
                link = RefLink.OWN;
                if (existing.isPresent()) {
                    batch.updated++;
                } else {
                    batch.created++;
                }
            }
        }
        ref.point(
                entityType,
                entityId,
                link,
                record.version(),
                record.startAt(),
                record.endAt(),
                record.dataOrigin(),
                record.device());
        refs.save(ref);
    }

    // --- Sleep ---

    private void sleep(Batch batch, SleepRecord record) {
        DataType type = batch.enabled("sleep", StoredAs.SLEEP);
        if (type == null) {
            batch.skipped++;
            return;
        }
        requireOrder(record.startAt(), record.endAt());
        Optional<ExternalRef> existing = findRef(batch.userId, record.externalId());
        if (existing.isPresent() && existing.get().getVersion().equals(record.version())) {
            batch.unchanged++;
            return;
        }
        Optional<SleepSession> stored =
                existing.flatMap(ref -> sleeps.findByIdAndUserId(ref.getEntityId(), batch.userId));
        String before = stored.map(this::revision).orElse(null);
        SleepSession session = stored.orElseGet(() -> new SleepSession(batch.userId, record.externalId()));
        List<SyncApi.SleepStage> stages = record.stages() == null
                ? List.of()
                : record.stages().stream()
                        .sorted(Comparator.comparing(SyncApi.SleepStage::startAt))
                        .toList();
        session.set(
                LocalDate.ofInstant(record.endAt(), batch.zone),
                record.startAt(),
                record.endAt(),
                json.writeValueAsString(stages),
                record.dataOrigin(),
                record.device());
        sleeps.save(session);
        changesets.recordRevision(batch.changeset(), "sleep_session", session.getId(), before, revision(session));
        if (stored.isPresent()) {
            batch.updated++;
        } else {
            batch.created++;
        }
        ExternalRef ref = existing.orElseGet(() -> new ExternalRef(batch.userId, type.key(), record.externalId()));
        ref.point(
                "sleep_session",
                session.getId(),
                RefLink.OWN,
                record.version(),
                record.startAt(),
                record.endAt(),
                record.dataOrigin(),
                record.device());
        refs.save(ref);
    }

    private String revision(SleepSession session) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("occurredOn", session.getOccurredOn().toString());
        state.put("startAt", session.getStartAt().toString());
        state.put("endAt", session.getEndAt().toString());
        state.put("stages", json.readTree(session.getStages()));
        return json.writeValueAsString(state);
    }

    // --- Heart rate ---

    private void heartRateDay(Batch batch, SyncApi.HeartRateDay summary) {
        if (batch.enabled("heartRate", StoredAs.HEART_RATE) == null) {
            batch.skipped++;
            return;
        }
        HrDaily day = heartRateDay(batch, summary.date());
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

    private HrDaily heartRateDay(Batch batch, LocalDate date) {
        return heartRateDays.findByUserIdAndDate(batch.userId, date).orElseGet(() -> new HrDaily(batch.userId, date));
    }

    /** Keeps raw samples only for sync.hrRawRetentionDays, and sweeps older ones out on every sync. */
    private void heartRateSamples(Batch batch, List<SyncApi.HeartRateSample> samples) {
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
        heartRateSamples.deleteBefore(batch.userId, retentionDays > 0 ? keepFrom : batch.now.plusSeconds(1));
    }

    // --- Deletions ---

    private void delete(Batch batch, String externalId) {
        Optional<ExternalRef> found = findRef(batch.userId, externalId);
        if (found.isEmpty()) {
            return;
        }
        ExternalRef ref = found.get();
        boolean isEntry = "activity_entry".equals(ref.getEntityType()) || "measurement".equals(ref.getEntityType());
        if (ref.getLink() == RefLink.OWN && isEntry && !entries.available()) {
            batch.defer(types.find(ref.getRecordType()).orElseThrow());
            return;
        }
        removeTarget(batch.userId, batch::changeset, ref);
        refs.delete(ref);
        batch.deleted++;
    }

    /** Removes what a record became: never a measurement logged by hand that it merged with. */
    void removeTarget(UUID userId, Supplier<UUID> changeset, ExternalRef ref) {
        switch (ref.getLink()) {
            case MERGED -> {}
            case ATTACHED -> workouts.detach(userId, ref.getEntityId(), ref.getExternalId());
            case OWN -> {
                switch (ref.getEntityType()) {
                    case "activity_entry" ->
                        // Daily totals share one entry: delete it with the last of them.
                        deleteEntryIfLast(userId, changeset, ref, EntryKind.ACTIVITY);
                    case "measurement" ->
                        entries.delete(userId, changeset.get(), EntryKind.MEASUREMENT, ref.getEntityId());
                    case "sleep_session" ->
                        sleeps.findByIdAndUserId(ref.getEntityId(), userId).ifPresent(session -> {
                            changesets.recordRevision(
                                    changeset.get(), "sleep_session", session.getId(), revision(session), null);
                            sleeps.delete(session);
                        });
                    default -> throw new IllegalStateException("Unknown entity type " + ref.getEntityType());
                }
            }
        }
    }

    private void deleteEntryIfLast(UUID userId, Supplier<UUID> changeset, ExternalRef ref, EntryKind kind) {
        long others = refs.findByUserIdAndEntityIdInAndLink(userId, List.of(ref.getEntityId()), RefLink.OWN).stream()
                .filter(other -> !Objects.equals(other.getId(), ref.getId()))
                .count();
        if (others == 0) {
            entries.delete(userId, changeset.get(), kind, ref.getEntityId());
        }
    }

    // --- Where each type got to ---

    private void report(Batch batch, List<SyncApi.TypeReport> reports) {
        Map<String, HealthSyncState> byType = states.findByUserId(batch.userId).stream()
                .collect(Collectors.toMap(HealthSyncState::getRecordType, state -> state));
        Set<String> reported = new LinkedHashSet<>();
        for (SyncApi.TypeReport report : reports) {
            if (types.find(report.recordType()).isEmpty()) {
                continue;
            }
            reported.add(report.recordType());
            HealthSyncState state =
                    byType.computeIfAbsent(report.recordType(), key -> new HealthSyncState(batch.userId, key));
            if (batch.deferred.contains(report.recordType())) {
                state.failed(batch.now, ENTRIES_UNAVAILABLE);
            } else if (report.error() != null) {
                state.failed(batch.now, report.error());
            } else {
                state.synced(batch.now, report.changeToken());
            }
            states.save(state);
        }
        for (String key : batch.deferred) {
            if (!reported.contains(key)) {
                HealthSyncState state = byType.computeIfAbsent(key, k -> new HealthSyncState(batch.userId, k));
                state.failed(batch.now, ENTRIES_UNAVAILABLE);
                states.save(state);
            }
        }
    }

    // --- Helpers ---

    private Optional<ExternalRef> findRef(UUID userId, String externalId) {
        return refs.findByUserIdAndSourceAndExternalId(userId, ExternalRef.HEALTH_CONNECT, externalId);
    }

    private static void requireOrder(Instant start, Instant end) {
        if (!end.isAfter(start)) {
            throw problem(HttpStatus.BAD_REQUEST, "A record ends before it starts.");
        }
    }

    private static ErrorResponseException problem(HttpStatus status, String detail) {
        return new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(status, detail), null);
    }

    /** One batch's user, settings and running counts. */
    private final class Batch {
        final UUID userId;
        final ZoneId zone;
        final Set<String> enabledKeys;
        final Instant now;
        final Set<String> deferred = new LinkedHashSet<>();
        private @Nullable UUID changesetId;
        int created;
        int updated;
        int unchanged;
        int deleted;
        int merged;
        int attached;
        int skipped;

        Batch(UUID userId, ZoneId zone, Set<String> enabledKeys, Instant now) {
            this.userId = userId;
            this.zone = zone;
            this.enabledKeys = enabledKeys;
            this.now = now;
        }

        /** The type, if it's switched on and stored this way. */
        @Nullable
        DataType enabled(String key, StoredAs storedAs) {
            return types.find(key)
                    .filter(type -> type.storedAs() == storedAs && enabledKeys.contains(key))
                    .orElse(null);
        }

        void defer(DataType type) {
            deferred.add(type.key());
        }

        UUID changeset() {
            if (changesetId == null) {
                changesetId = changesets.open(userId, CHANGESET_DESCRIPTION);
            }
            return changesetId;
        }
    }
}
