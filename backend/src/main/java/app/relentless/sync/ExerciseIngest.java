package app.relentless.sync;

import app.relentless.library.LibraryService;
import app.relentless.sync.SyncApi.ExerciseRecord;
import app.relentless.sync.seams.DeviceExercise;
import app.relentless.sync.seams.DeviceProvenance;
import app.relentless.sync.seams.EntryKind;
import app.relentless.sync.seams.LoggedWorkout;
import app.relentless.training.TrainingWorkouts;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * A sync batch's exercise sessions (FR-DEV-06, FR-TRN-14). One that overlaps a workout logged in the
 * app attaches to it ({@link OverlapRules#sameSession}); the rest are weighed against other apps'
 * sessions ({@link SessionContest}, settled by {@link RecordContests}), and one that counts becomes
 * its own activity entry.
 */
@Component
class ExerciseIngest {

    private final ExternalRefRepository refs;
    private final TrainingWorkouts workouts;
    private final LibraryService library;
    private final BmrInForce bmr;
    private final JsonMapper json;

    ExerciseIngest(
            ExternalRefRepository refs,
            TrainingWorkouts workouts,
            LibraryService library,
            BmrInForce bmr,
            JsonMapper json) {
        this.refs = refs;
        this.workouts = workouts;
        this.library = library;
        this.bmr = bmr;
        this.json = json;
    }

    void take(SyncBatch batch, ExerciseRecord record) {
        if (OwnRecords.isOwn(record.dataOrigin())) {
            batch.skipped++; // Relentless wrote it: never read back (FR-DEV-13).
            return;
        }
        DataType type = batch.enabled("exercise", StoredAs.EXERCISE);
        if (type == null) {
            batch.skipped++;
            return;
        }
        SyncBatch.requireOrder(record.startAt(), record.endAt());
        Optional<ExternalRef> existing = batch.findRef(record.externalId());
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
            point(
                    ref,
                    SyncIngestService.WORKOUT,
                    ref.getEntityId(),
                    RefLink.ATTACHED,
                    record,
                    json.writeValueAsString(record));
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
                json.writeValueAsString(record));
    }

    /** A device session attached to a workout went: the workout loses its figures. */
    void detach(SyncBatch batch, ExternalRef ref) {
        workouts.detach(batch.userId, ref.getEntityId(), ref.getExternalId());
    }

    /**
     * The session with the largest full burn any device measured for the workout (FR-DEV-06,
     * FR-TRN-14): this record's, or another app's or device's already attached to it, such as a ring
     * as well as a watch. Whatever the device, the largest measured burn counts.
     */
    private DeviceExercise largest(SyncBatch batch, UUID workoutId, ExternalRef self, DeviceExercise exercise) {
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

    /**
     * Attaches a device session to a workout logged in the app that it overlaps: the watch's figures
     * go on the workout instead of a second activity.
     *
     * @return whether there was one
     */
    private boolean attach(SyncBatch batch, ExternalRef ref, @Nullable RefLink before, ExerciseRecord record) {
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
        point(
                ref,
                SyncIngestService.WORKOUT,
                workout.get().id(),
                RefLink.ATTACHED,
                record,
                json.writeValueAsString(record));
        return true;
    }

    /** The session's figures, with active kcal worked out where the device gave none. */
    private DeviceExercise deviceExercise(SyncBatch batch, ExternalRef ref, ExerciseRecord record) {
        Duration length = Duration.between(record.startAt(), record.endAt());
        ActiveEnergy.Result active = bmr.work(
                batch,
                record.activeKcal(),
                record.totalKcal(),
                record.startAt(),
                LocalDate.ofInstant(record.startAt(), batch.zone),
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

    /** A device session that counts, as settled ({@link SessionContest.Sessions#write}): its own activity entry. */
    void write(SyncBatch batch, ExternalRef ref, @Nullable RefLink before, String held, Consumer<UUID> then) {
        ExerciseRecord record = json.readValue(held, ExerciseRecord.class);
        if (attach(batch, ref, before, record)) {
            // A workout logged since takes it, as it would have when it came in.
            then.accept(ref.getEntityId());
            return;
        }
        DeviceExercise exercise = deviceExercise(batch, ref, record);
        if (before == RefLink.OWN) {
            batch.update(ref.getEntityId(), exercise);
            point(ref, SyncIngestService.ACTIVITY_ENTRY, ref.getEntityId(), RefLink.OWN, record, held);
            then.accept(ref.getEntityId());
            return;
        }
        batch.pending.create(SyncBatch.hubOf(ref), exercise, id -> {
            point(ref, SyncIngestService.ACTIVITY_ENTRY, id, RefLink.OWN, record, held);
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

    private void point(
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
}
