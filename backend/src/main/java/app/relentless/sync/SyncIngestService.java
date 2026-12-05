package app.relentless.sync;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.history.ChangeOrigin;
import app.relentless.history.Changeset;
import app.relentless.history.ChangesetService;
import app.relentless.library.LibraryService;
import app.relentless.settings.SettingsService;
import app.relentless.sync.SyncApi.DeviceDayTotals;
import app.relentless.sync.SyncApi.ExerciseRecord;
import app.relentless.sync.SyncApi.MeasurementRecord;
import app.relentless.sync.SyncApi.SleepRecord;
import app.relentless.sync.seams.DeviceDay;
import app.relentless.sync.seams.DeviceEntry;
import app.relentless.sync.seams.DeviceEntryWriter;
import app.relentless.sync.seams.DeviceExercise;
import app.relentless.sync.seams.DeviceMeasurement;
import app.relentless.sync.seams.DeviceProvenance;
import app.relentless.sync.seams.EntryKind;
import app.relentless.sync.seams.EntryReader;
import app.relentless.sync.seams.EstimatedBmr;
import app.relentless.sync.seams.LoggedMeasurement;
import app.relentless.sync.seams.LoggedWorkout;
import app.relentless.sync.seams.WorkoutSessions;
import app.relentless.user.ProfileService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Takes in batches of records from a phone's health hub, Health Connect or Apple Health (FR-DEV-03
 * to FR-DEV-06, FR-DEV-11). Each hub has its own ids and sync state; where both send the same day,
 * the larger figure wins (FR-DEV-12).
 *
 * <ul>
 *   <li><b>Dedupe.</b> Every record is matched on its hub's id in {@code external_ref}. One
 *       whose version hasn't changed is skipped; a changed one updates what it became in place,
 *       keeping its id, so overrides that point at it survive (FR-HIST-04); a deleted one deletes it.
 *       Daily totals have no record id, so their key is the type and date.
 *   <li><b>Steps and other daily totals</b>: each day, for each type, the app with the largest
 *       total wins; apps are never added up ({@link LargestApps}, FR-DEV-06, D74).
 *   <li><b>Active calories</b> are total minus basal where no app shares them ({@link ActiveEnergy}).
 *   <li><b>Exercise</b> that overlaps a workout logged in the app attaches to it ({@link
 *       OverlapRules#sameSession}).
 *   <li><b>Sessions</b>, workouts and sleep: of other apps' that overlap, the longer counts, across
 *       syncs and hubs ({@link SessionContest}, D74).
 *   <li><b>Measurements</b> that match one logged by hand merge with it ({@link
 *       OverlapRules#sameReading}). Of other apps' readings of a type within half an hour, the
 *       latest counts, across syncs and hubs ({@link ReadingContest}, D74).
 * </ul>
 *
 * <p>A batch is one transaction. Its entry changes go to the logging feature together at the end, as
 * a few changesets with origin sync; its sleep sessions are one more. All can be undone.
 */
@Service
public class SyncIngestService {

    private static final String BMR_TYPE = "basalMetabolicRate";
    private static final String RESTING_HR_TYPE = "restingHeartRate";
    static final String ACTIVITY_ENTRY = "activity_entry";
    static final String MEASUREMENT = "measurement";
    static final String WORKOUT = "workout_session";

    private final HealthConnectTypes types;
    private final ExternalRefRepository refs;
    private final SleepSessionRepository sleeps;
    private final SleepRevisionStore sleepRevisions;
    private final HrDailyRepository heartRateDays;
    private final HrSamples heartRateSamples;
    private final StepsByHourRepository stepsByHour;
    private final DeviceDays deviceDays;
    private final HealthSyncStateRepository states;
    private final DeviceEntryWriter entries;
    private final EntryReader entryReader;
    private final ReadingContest readingContest;
    private final SessionContest sessionContest;
    private final ChangesetService changesets;
    private final WorkoutSessions workouts;
    private final EstimatedBmr estimatedBmr;
    private final LibraryService library;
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
            SleepRevisionStore sleepRevisions,
            HrDailyRepository heartRateDays,
            HrSamples heartRateSamples,
            StepsByHourRepository stepsByHour,
            DeviceDays deviceDays,
            HealthSyncStateRepository states,
            DeviceEntryWriter entries,
            EntryReader entryReader,
            ReadingContest readingContest,
            SessionContest sessionContest,
            ChangesetService changesets,
            WorkoutSessions workouts,
            EstimatedBmr estimatedBmr,
            LibraryService library,
            SettingsService settings,
            ConsentService consents,
            ProfileService profiles,
            RowLevelSecurity rowLevelSecurity,
            JsonMapper json,
            Clock clock) {
        this.types = types;
        this.refs = refs;
        this.sleeps = sleeps;
        this.sleepRevisions = sleepRevisions;
        this.heartRateDays = heartRateDays;
        this.heartRateSamples = heartRateSamples;
        this.stepsByHour = stepsByHour;
        this.deviceDays = deviceDays;
        this.states = states;
        this.entries = entries;
        this.entryReader = entryReader;
        this.readingContest = readingContest;
        this.sessionContest = sessionContest;
        this.changesets = changesets;
        this.workouts = workouts;
        this.estimatedBmr = estimatedBmr;
        this.library = library;
        this.settings = settings;
        this.consents = consents;
        this.profiles = profiles;
        this.rowLevelSecurity = rowLevelSecurity;
        this.json = json;
        this.clock = clock;
    }

    @Transactional
    public SyncApi.SyncBatchResponse ingest(UUID userId, Hub hub, SyncApi.SyncBatchRequest request) {
        rowLevelSecurity.bindUser(userId);
        if (!consents.isCurrent(userId, ConsentKind.HEALTH_DATA)) {
            throw problem(HttpStatus.FORBIDDEN, "Agree to storing your health information first.");
        }
        Batch batch = new Batch(
                userId,
                hub,
                ZoneId.of(profiles.get(userId).timezone()),
                SyncStatusService.enabledKeys(types, hub, states.findByUserIdAndHub(userId, hub.id())),
                clock.instant());

        // Measurements first: a day's active calories use the basal metabolic rate in force.
        request.measurementsOrEmpty().forEach(record -> measurement(batch, record));
        request.daysOrEmpty().forEach(day -> day(batch, day));
        request.exercisesOrEmpty().forEach(record -> exercise(batch, record));
        request.sleepOrEmpty().forEach(record -> sleep(batch, record));
        request.heartRateDaysOrEmpty().forEach(day -> heartRateDay(batch, day));
        heartRateSamples(batch, request.heartRateSamplesOrEmpty());
        request.deletionsOrEmpty().forEach(deletion -> delete(batch, deletion.externalId()));
        settleReadings(batch);
        settleSessions(batch);
        batch.flush();
        report(batch, request.typesOrEmpty());

        refs.flush();
        return new SyncApi.SyncBatchResponse(
                batch.created,
                batch.updated,
                batch.unchanged,
                batch.deleted,
                batch.merged,
                batch.attached,
                batch.skipped);
    }

    // --- Measurements ---

    private void measurement(Batch batch, MeasurementRecord record) {
        if (OwnRecords.isOwn(record.dataOrigin())) {
            batch.skipped++; // Relentless wrote it: never read back (FR-DEV-13).
            return;
        }
        DataType type = batch.enabled(record.recordType(), StoredAs.MEASUREMENT);
        if (type == null) {
            batch.skipped++;
            return;
        }
        if (type.key().equals(BMR_TYPE)) {
            batch.bmrReadings.add(new BmrReading(record.at(), record.value()));
        }
        if (type.key().equals(RESTING_HR_TYPE)) {
            HrDaily day = heartRateDay(batch, LocalDate.ofInstant(record.at(), batch.zone));
            day.setRestingBpm((short) Math.round(record.value()));
            heartRateDays.save(day);
        }
        Optional<ExternalRef> existing = findRef(batch, record.externalId());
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
                    MEASUREMENT,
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
     * Settles which of several apps' readings count (FR-DEV-06, D74), across this sync and the ones
     * before: what the readings that came in, changed or went did to those around them.
     */
    private void settleReadings(Batch batch) {
        if (batch.readings.isEmpty()) {
            return;
        }
        ReadingContest.Outcome outcome = readingContest.settle(batch.userId, batch.readings, batch.pending);
        batch.created += outcome.created;
        batch.updated += outcome.updated;
        batch.merged += outcome.outranked;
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
        Duration window = batch.mergeWindow();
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

    // --- Daily totals ---

    private void day(Batch batch, DeviceDayTotals sent) {
        // From each app's totals, the largest of each type (D74); a phone from before chose already.
        DeviceDayTotals totals = LargestApps.choose(sent);
        if (OwnRecords.allOwn(totals.dataOrigins())) {
            batch.skipped++; // Relentless wrote it: never read back (FR-DEV-13).
            return;
        }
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

        LocalDate date = totals.date();
        Instant dayStart = date.atStartOfDay(batch.zone).toInstant();
        Instant dayEnd = date.plusDays(1).atStartOfDay(batch.zone).toInstant();
        Instant until = totals.asOf().isBefore(dayEnd) ? totals.asOf() : dayEnd;
        Map<Hub, Map<String, ExternalRef>> refsByHub = deviceDays.refs(batch.userId, date);
        Map<String, ExternalRef> existing = refsByHub.getOrDefault(batch.hub, Map.of());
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
                bmrRecord.isPresent() ? OptionalDouble.empty() : estimatedBmr.kcalPerDay(batch.userId, date),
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

        String origins = totals.dataOrigins() == null || totals.dataOrigins().isEmpty()
                ? null
                : String.join(",", totals.dataOrigins());
        existing.forEach((key, ref) -> {
            if (!versions.containsKey(key)) {
                refs.delete(ref);
            }
        });
        HubDay mine = new HubDay(
                (Integer) present.get("steps"),
                present.containsKey("steps") ? totals.stepsByHour() : null,
                totalKcal,
                active.kcal(),
                active.method(),
                (Double) present.get("distance"),
                (Double) present.get("floors"),
                totals.asOf(),
                origins);
        deviceDays.store(batch.userId, batch.hub, date, mine);

        // The day has one device entry, whichever hub made it, with the larger of the hubs' figures
        // (FR-DEV-12). With one phone, it's that phone's day as before.
        List<HubDay> days = new ArrayList<>(HubDay.present(List.of(mine)));
        days.addAll(deviceDays.others(batch.userId, date, batch.hub, refsByHub));
        UUID entryId = DeviceDays.entryId(refsByHub).orElse(null);
        if (days.isEmpty()) {
            // Every total of the day has gone: so does its entry.
            saveHours(batch, date, null);
            if (entryId != null) {
                batch.delete(EntryKind.ACTIVITY, entryId);
            }
            batch.deleted++;
            return;
        }
        HubDay combined = HubDay.combine(days);
        saveHours(batch, date, combined.steps() == null ? null : combined.stepsByHour());
        DeviceDay day = combined.asEntry(date);
        Consumer<UUID> point = entityId -> versions.forEach((key, version) -> {
            ExternalRef ref = existing.getOrDefault(
                    key, new ExternalRef(batch.userId, batch.hub.id(), key, DeviceDays.externalId(key, date)));
            ref.point(ACTIVITY_ENTRY, entityId, RefLink.OWN, version, dayStart, until, origins, null);
            refs.save(ref);
        });
        if (entryId == null) {
            batch.create(day, point);
            batch.created++;
        } else {
            batch.update(entryId, day);
            point.accept(entryId);
            batch.updated++;
        }
    }

    /** Keeps the day's steps hour by hour, or removes them when the day has no steps any more. */
    private void saveHours(Batch batch, LocalDate date, @Nullable List<Integer> hours) {
        Optional<StepsByHour> stored = stepsByHour.findByUserIdAndDate(batch.userId, date);
        if (hours == null) {
            stored.ifPresent(stepsByHour::delete);
            return;
        }
        StepsByHour row = stored.orElseGet(() -> new StepsByHour(batch.userId, date));
        row.setHours(json.writeValueAsString(hours));
        stepsByHour.save(row);
    }

    /** The basal metabolic rate in force at a time: from this batch, or stored before. */
    private OptionalDouble latestBmr(Batch batch, Instant atOrBefore) {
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

    // --- Exercise ---

    /**
     * The session with the largest full burn any device measured for the workout (FR-DEV-06,
     * FR-TRN-14): this record's, or another app's or device's already attached to it, such as a ring
     * as well as a watch. Whatever the device, the largest measured burn counts.
     */
    private DeviceExercise largest(Batch batch, UUID workoutId, ExternalRef self, DeviceExercise exercise) {
        Double best = exercise.fullKcal();
        for (ExternalRef other :
                refs.findByUserIdAndEntityIdInAndLink(batch.userId, List.of(workoutId), RefLink.ATTACHED)) {
            java.math.BigDecimal measured = other.getFullKcal();
            if (other.getExternalId().equals(self.getExternalId()) || measured == null) {
                continue;
            }
            double kcal = measured.doubleValue();
            if (best == null || kcal > best) {
                best = kcal;
            }
        }
        if (Objects.equals(best, exercise.fullKcal())) {
            return exercise;
        }
        return new DeviceExercise(
                exercise.externalId(),
                exercise.startAt(),
                exercise.endAt(),
                exercise.exerciseType(),
                exercise.title(),
                best,
                exercise.activeKcal(),
                exercise.activeKcalMethod(),
                exercise.distanceM(),
                exercise.minHeartRate(),
                exercise.avgHeartRate(),
                exercise.maxHeartRate(),
                exercise.provenance());
    }

    private void exercise(Batch batch, ExerciseRecord record) {
        if (OwnRecords.isOwn(record.dataOrigin())) {
            batch.skipped++; // Relentless wrote it: never read back (FR-DEV-13).
            return;
        }
        DataType type = batch.enabled("exercise", StoredAs.EXERCISE);
        if (type == null) {
            batch.skipped++;
            return;
        }
        requireOrder(record.startAt(), record.endAt());
        Optional<ExternalRef> existing = findRef(batch, record.externalId());
        if (existing.isPresent() && existing.get().getVersion().equals(record.version())) {
            batch.unchanged++;
            return;
        }
        ExternalRef ref = existing.orElseGet(
                () -> new ExternalRef(batch.userId, batch.hub.id(), type.key(), record.externalId()));
        @Nullable RefLink before = existing.map(ExternalRef::getLink).orElse(null);
        if (before == RefLink.ATTACHED) {
            DeviceExercise exercise = deviceExercise(batch, ref, record);
            workouts.attach(batch.userId, ref.getEntityId(), largest(batch, ref.getEntityId(), ref, exercise));
            pointExercise(ref, WORKOUT, ref.getEntityId(), RefLink.ATTACHED, record, json(record));
            batch.updated++;
            return;
        }
        if (attach(batch, ref, before, record)) {
            batch.attached++;
            return;
        }
        // Weighed against other apps' sessions around it, which may be longer (D74).
        batch.sessions.enter(
                SessionContest.Kind.EXERCISE,
                ref,
                before,
                new SessionContest.Span(record.startAt(), record.endAt()),
                record.dataOrigin(),
                record.device(),
                record.version(),
                json(record));
    }

    /**
     * Attaches a device session to a workout logged in the app that it overlaps: the watch's figures
     * go on the workout instead of a second activity.
     *
     * @return whether there was one
     */
    private boolean attach(Batch batch, ExternalRef ref, @Nullable RefLink before, ExerciseRecord record) {
        // A workout that finishes after its watch session synced takes the session over then
        // (WatchWorkoutLinks.claim), since the record comes again only if it changes.
        Optional<LoggedWorkout> workout = workouts.overlapping(batch.userId, record.startAt(), record.endAt()).stream()
                .filter(w -> OverlapRules.sameSession(w.startedAt(), w.endedAt(), record.startAt(), record.endAt()))
                .findFirst();
        if (workout.isEmpty()) {
            return false;
        }
        DeviceExercise exercise = deviceExercise(batch, ref, record);
        if (before == RefLink.OWN) {
            batch.delete(EntryKind.ACTIVITY, ref.getEntityId());
            // Sessions it beat may count again.
            batch.sessions.vacate(
                    SessionContest.Kind.EXERCISE,
                    new SessionContest.Span(ref.getRecordStartAt(), ref.getRecordEndAt()));
        }
        workouts.attach(
                batch.userId, workout.get().id(), largest(batch, workout.get().id(), ref, exercise));
        pointExercise(ref, WORKOUT, workout.get().id(), RefLink.ATTACHED, record, json(record));
        return true;
    }

    /** The session's figures, with active kcal worked out where the device gave none. */
    private DeviceExercise deviceExercise(Batch batch, ExternalRef ref, ExerciseRecord record) {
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
        ref.setActiveKcal(exercise.activeKcal());
        ref.setTotalKcal(exercise.totalKcal());
        return exercise;
    }

    /** A device session that counts, as settled ({@link Sessions#write}): its own activity entry. */
    private void writeExercise(
            Batch batch, ExternalRef ref, @Nullable RefLink before, String held, Consumer<UUID> then) {
        ExerciseRecord record = json.readValue(held, ExerciseRecord.class);
        if (attach(batch, ref, before, record)) {
            // A workout logged since takes it, as it would have when it came in.
            then.accept(ref.getEntityId());
            return;
        }
        DeviceExercise exercise = deviceExercise(batch, ref, record);
        if (before == RefLink.OWN) {
            batch.update(ref.getEntityId(), exercise);
            pointExercise(ref, ACTIVITY_ENTRY, ref.getEntityId(), RefLink.OWN, record, held);
            then.accept(ref.getEntityId());
            return;
        }
        batch.pending.create(hubOf(ref), exercise, id -> {
            pointExercise(ref, ACTIVITY_ENTRY, id, RefLink.OWN, record, held);
            then.accept(id);
        });
        // The watch's burn teaches a matching library activity its typical burn (FR-ACT-04).
        Double activeKcal = exercise.activeKcal();
        if (before == null && activeKcal != null) {
            library.observeMatching(
                    batch.userId,
                    LoggedEntries.exerciseName(exercise),
                    LoggedEntries.activityType(exercise.exerciseType()),
                    BigDecimal.valueOf(activeKcal),
                    BigDecimal.valueOf(exercise.durationMinutes()),
                    true);
        }
    }

    private void pointExercise(
            ExternalRef ref, String entityType, UUID entityId, RefLink link, ExerciseRecord record, String held) {
        ref.setHeldRecord(held);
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
        if (OwnRecords.isOwn(record.dataOrigin())) {
            batch.skipped++; // Relentless wrote it: never read back (FR-DEV-13).
            return;
        }
        DataType type = batch.enabled("sleep", StoredAs.SLEEP);
        if (type == null) {
            batch.skipped++;
            return;
        }
        requireOrder(record.startAt(), record.endAt());
        Optional<ExternalRef> existing = findRef(batch, record.externalId());
        if (existing.isPresent() && existing.get().getVersion().equals(record.version())) {
            batch.unchanged++;
            return;
        }
        ExternalRef ref = existing.orElseGet(
                () -> new ExternalRef(batch.userId, batch.hub.id(), type.key(), record.externalId()));
        // Weighed against other apps' nights around it, which may be longer (D74).
        batch.sessions.enter(
                SessionContest.Kind.SLEEP,
                ref,
                existing.map(ExternalRef::getLink).orElse(null),
                new SessionContest.Span(record.startAt(), record.endAt()),
                record.dataOrigin(),
                record.device(),
                record.version(),
                json(record));
    }

    /** A night's sleep that counts, as settled ({@link Sessions#write}): its own sleep session. */
    private void writeSleep(Batch batch, ExternalRef ref, @Nullable RefLink before, String held, Consumer<UUID> then) {
        SleepRecord record = json.readValue(held, SleepRecord.class);
        Optional<SleepSession> stored =
                before == RefLink.OWN ? sleeps.findByIdAndUserId(ref.getEntityId(), batch.userId) : Optional.empty();
        JsonNode beforeState = stored.map(sleepRevisions::state).orElse(null);
        Hub hub = hubOf(ref);
        SleepSession session = stored.orElseGet(() -> before == RefLink.OWN
                // Undone since: the record coming back brings the session back under its old id.
                ? new SleepSession(ref.getEntityId(), batch.userId, hub.id(), record.externalId())
                : new SleepSession(batch.userId, hub.id(), record.externalId()));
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
        changesets.record(
                batch.sleepChangeset(),
                SleepRevisionStore.ENTITY_TYPE,
                session.getId(),
                beforeState,
                sleepRevisions.state(session));
        ref.setHeldRecord(held);
        ref.point(
                SleepRevisionStore.ENTITY_TYPE,
                session.getId(),
                RefLink.OWN,
                record.version(),
                record.startAt(),
                record.endAt(),
                record.dataOrigin(),
                record.device());
        refs.save(ref);
        then.accept(session.getId());
    }

    /** Removes a night's sleep session, recorded so it can be undone. */
    private void removeSleep(Batch batch, UUID sessionId) {
        sleeps.findByIdAndUserId(sessionId, batch.userId).ifPresent(session -> {
            changesets.record(
                    batch.sleepChangeset(),
                    SleepRevisionStore.ENTITY_TYPE,
                    session.getId(),
                    sleepRevisions.state(session),
                    null);
            sleeps.delete(session);
        });
    }

    /** A night stored before records were held, as its record would have been. */
    private Optional<String> rebuiltSleep(UUID userId, ExternalRef ref) {
        return sleeps.findByIdAndUserId(ref.getEntityId(), userId).map(session -> {
            List<SyncApi.SleepStage> stages = List.of(json.readValue(session.getStages(), SyncApi.SleepStage[].class));
            return json(new SleepRecord(
                    ref.getExternalId(),
                    ref.getVersion(),
                    session.getStartAt(),
                    session.getEndAt(),
                    stages,
                    ref.getDataOrigin(),
                    ref.getDevice()));
        });
    }

    // --- Sessions from several apps ---

    /**
     * Settles which of several apps' sessions count (FR-DEV-06, D74), across this sync and the ones
     * before: what the sessions that came in, changed or went did to those around them.
     */
    private void settleSessions(Batch batch) {
        if (batch.sessions.isEmpty()) {
            return;
        }
        SessionContest.Outcome outcome = sessionContest.settle(batch.userId, batch.sessions, new Sessions(batch));
        batch.created += outcome.created;
        batch.updated += outcome.updated;
        batch.merged += outcome.outranked;
    }

    /**
     * After a hub's data is deleted: the other hub's sessions that lost to its sessions count again.
     * Called inside the disconnect's transaction, bound to the user.
     */
    void settleSessionsAfterDisconnect(UUID userId, Hub hub, List<ExternalRef> gone) {
        Batch batch = new Batch(userId, hub, ZoneId.of(profiles.get(userId).timezone()), Set.of(), clock.instant());
        for (ExternalRef ref : gone) {
            SessionContest.Kind kind = sessionKind(ref);
            if (kind != null && (ref.getLink() == RefLink.OWN || ref.getLink() == RefLink.OUTRANKED)) {
                batch.sessions.vacate(kind, new SessionContest.Span(ref.getRecordStartAt(), ref.getRecordEndAt()));
            }
        }
        settleSessions(batch);
        batch.flush();
    }

    /** The kind of session a record is, or null if it isn't one. */
    private static SessionContest.@Nullable Kind sessionKind(ExternalRef ref) {
        for (SessionContest.Kind kind : SessionContest.Kind.values()) {
            if (kind.recordType.equals(ref.getRecordType()) && kind.entityType.equals(ref.getEntityType())) {
                return kind;
            }
        }
        return null;
    }

    /** What sessions become, for {@link SessionContest}. */
    private final class Sessions implements SessionContest.Sessions {
        private final Batch batch;

        Sessions(Batch batch) {
            this.batch = batch;
        }

        @Override
        public void write(
                SessionContest.Kind kind,
                ExternalRef ref,
                @Nullable RefLink before,
                String record,
                Consumer<UUID> then) {
            switch (kind) {
                case EXERCISE -> writeExercise(batch, ref, before, record, then);
                case SLEEP -> writeSleep(batch, ref, before, record, then);
            }
        }

        @Override
        public void remove(SessionContest.Kind kind, ExternalRef ref) {
            switch (kind) {
                case EXERCISE -> batch.delete(EntryKind.ACTIVITY, ref.getEntityId());
                case SLEEP -> removeSleep(batch, ref.getEntityId());
            }
        }

        @Override
        public boolean takesPart(SessionContest.Kind kind, ExternalRef ref, boolean arriving) {
            return switch (kind) {
                case EXERCISE -> entryReader.deviceEntryLive(batch.userId, ref.getEntityId());
                // An undone night comes back when its record does.
                case SLEEP ->
                    arriving
                            || sleeps.findByIdAndUserId(ref.getEntityId(), batch.userId)
                                    .isPresent();
            };
        }

        @Override
        public Optional<String> rebuild(SessionContest.Kind kind, ExternalRef ref) {
            return switch (kind) {
                // Its figures are on its entry only in part, so it keeps counting as it is.
                case EXERCISE -> Optional.empty();
                case SLEEP -> rebuiltSleep(batch.userId, ref);
            };
        }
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
        if (retentionDays > 0) {
            heartRateSamples.deleteBefore(batch.userId, keepFrom);
        } else {
            heartRateSamples.deleteAll(batch.userId);
        }
    }

    // --- Deletions ---

    private void delete(Batch batch, String externalId) {
        Optional<ExternalRef> found = findRef(batch, externalId);
        if (found.isEmpty()) {
            return;
        }
        ExternalRef ref = found.get();
        switch (ref.getLink()) {
            // A measurement logged by hand that the reading merged with stays: it was the user's own.
            case MERGED -> {}
            // It counted nowhere, but one it beat may count now.
            case OUTRANKED -> vacate(batch, ref);
            case ATTACHED -> workouts.detach(batch.userId, ref.getEntityId(), ref.getExternalId());
            case OWN -> {
                switch (ref.getEntityType()) {
                    case ACTIVITY_ENTRY -> batch.delete(EntryKind.ACTIVITY, ref.getEntityId());
                    case MEASUREMENT -> batch.delete(EntryKind.MEASUREMENT, ref.getEntityId());
                    case SleepRevisionStore.ENTITY_TYPE -> removeSleep(batch, ref.getEntityId());
                    default -> throw new IllegalStateException("Unknown entity type " + ref.getEntityType());
                }
                // One it beat counts again.
                vacate(batch, ref);
            }
        }
        refs.delete(ref);
        batch.deleted++;
    }

    /** A record that took part in a contest went, so the ones around it are weighed again. */
    private static void vacate(Batch batch, ExternalRef ref) {
        if (MEASUREMENT.equals(ref.getEntityType())) {
            batch.readings.vacate(ref.getRecordType(), ref.getRecordStartAt());
            return;
        }
        SessionContest.Kind kind = sessionKind(ref);
        if (kind != null) {
            batch.sessions.vacate(kind, new SessionContest.Span(ref.getRecordStartAt(), ref.getRecordEndAt()));
        }
    }

    // --- Where each type got to ---

    private void report(Batch batch, List<SyncApi.TypeReport> reports) {
        Map<String, HealthSyncState> byType = states.findByUserIdAndHub(batch.userId, batch.hub.id()).stream()
                .collect(Collectors.toMap(HealthSyncState::getRecordType, state -> state));
        for (SyncApi.TypeReport report : reports) {
            if (types.find(report.recordType()).isEmpty()) {
                continue;
            }
            HealthSyncState state = byType.computeIfAbsent(
                    report.recordType(), key -> new HealthSyncState(batch.userId, batch.hub, key));
            if (report.error() != null) {
                state.failed(batch.now, report.error());
            } else {
                state.synced(batch.now, report.changeToken());
            }
            states.save(state);
        }
    }

    // --- Helpers ---

    private Optional<ExternalRef> findRef(Batch batch, String externalId) {
        return refs.findByUserIdAndSourceAndExternalId(batch.userId, batch.hub.id(), externalId);
    }

    private String json(Object record) {
        return json.writeValueAsString(record);
    }

    private static Hub hubOf(ExternalRef ref) {
        return Hub.ofId(ref.getSource()).orElseThrow(() -> new IllegalStateException("Not a hub: " + ref.getSource()));
    }

    private static void requireOrder(Instant start, Instant end) {
        if (!end.isAfter(start)) {
            throw problem(HttpStatus.BAD_REQUEST, "A record ends before it starts.");
        }
    }

    private static ErrorResponseException problem(HttpStatus status, String detail) {
        return new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(status, detail), null);
    }

    private record BmrReading(Instant at, double kcalPerDay) {}

    /** One batch's user, settings, running counts, and the entry changes waiting to be written. */
    private final class Batch {
        final UUID userId;
        final Hub hub;
        final ZoneId zone;
        final Set<String> enabledKeys;
        final Instant now;
        final List<BmrReading> bmrReadings = new ArrayList<>();
        final Set<UUID> mergedInto = new HashSet<>();
        final ReadingContest.Round readings = new ReadingContest.Round();
        final SessionContest.Round sessions = new SessionContest.Round();
        final PendingEntries pending = new PendingEntries();
        private @Nullable Changeset sleepChangeset;
        private @Nullable Duration mergeWindow;
        int created;
        int updated;
        int unchanged;
        int deleted;
        int merged;
        int attached;
        int skipped;

        Batch(UUID userId, Hub hub, ZoneId zone, Set<String> enabledKeys, Instant now) {
            this.userId = userId;
            this.hub = hub;
            this.zone = zone;
            this.enabledKeys = enabledKeys;
            this.now = now;
        }

        /** How close in time a reading must be to one logged by hand to be the same reading. */
        Duration mergeWindow() {
            if (mergeWindow == null) {
                mergeWindow = Duration.ofMinutes(
                        settings.value(userId, "sync.measurementMergeMinutes").asInt());
            }
            return mergeWindow;
        }

        /** The type, if it's switched on and stored this way. */
        @Nullable
        DataType enabled(String key, StoredAs storedAs) {
            return types.find(key)
                    .filter(type -> type.storedAs() == storedAs && enabledKeys.contains(key))
                    .orElse(null);
        }

        /** Creates an entry when the batch is written, then hands its id on. */
        void create(DeviceEntry entry, Consumer<UUID> then) {
            pending.create(hub, entry, then);
        }

        void update(UUID entryId, DeviceEntry entry) {
            pending.update(entryId, entry);
        }

        void delete(EntryKind kind, UUID entryId) {
            pending.delete(kind, entryId);
        }

        void flush() {
            pending.apply(entries, userId, hub);
        }

        Changeset sleepChangeset() {
            if (sleepChangeset == null) {
                sleepChangeset = changesets.open(
                        userId, ChangeOrigin.SYNC, LoggedEntries.description(hub) + ": sleep", null, null);
            }
            return sleepChangeset;
        }
    }
}
