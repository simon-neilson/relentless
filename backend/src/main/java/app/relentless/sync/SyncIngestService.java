package app.relentless.sync;

import app.relentless.common.db.RowLevelSecurity;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
 * <p>Each kind of record has its own part ({@link MeasurementIngest}, {@link DailyTotalsIngest},
 * {@link ExerciseIngest}, {@link SleepIngest}, {@link HeartRateIngest}); {@link RecordContests}
 * settles which records count. A batch is one transaction. Its entry changes go to the logging feature together at the end, as
 * a few changesets with origin sync; its sleep sessions are one more. All can be undone.
 */
@Service
public class SyncIngestService {

    static final String ACTIVITY_ENTRY = "activity_entry";
    static final String MEASUREMENT = "measurement";
    static final String WORKOUT = "workout_session";

    private final SyncBatches batches;
    private final MeasurementIngest measurements;
    private final DailyTotalsIngest dailyTotals;
    private final ExerciseIngest exercises;
    private final SleepIngest sleep;
    private final HeartRateIngest heartRate;
    private final RecordContests contests;
    private final RowLevelSecurity rowLevelSecurity;

    SyncIngestService(
            SyncBatches batches,
            MeasurementIngest measurements,
            DailyTotalsIngest dailyTotals,
            ExerciseIngest exercises,
            SleepIngest sleep,
            HeartRateIngest heartRate,
            RecordContests contests,
            RowLevelSecurity rowLevelSecurity) {
        this.batches = batches;
        this.measurements = measurements;
        this.dailyTotals = dailyTotals;
        this.exercises = exercises;
        this.sleep = sleep;
        this.heartRate = heartRate;
        this.contests = contests;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    @Transactional
    public SyncApi.SyncBatchResponse ingest(UUID userId, Hub hub, SyncApi.SyncBatchRequest request) {
        rowLevelSecurity.bindUser(userId);
        SyncBatch batch = batches.open(userId, hub);

        // Measurements first: a day's active calories use the basal metabolic rate in force.
        request.measurementsOrEmpty().forEach(record -> measurements.take(batch, record));
        request.daysOrEmpty().forEach(day -> dailyTotals.take(batch, day));
        request.exercisesOrEmpty().forEach(record -> exercises.take(batch, record));
        request.sleepOrEmpty().forEach(record -> sleep.take(batch, record));
        request.heartRateDaysOrEmpty().forEach(day -> heartRate.day(batch, day));
        heartRate.samples(batch, request.heartRateSamplesOrEmpty());
        request.deletionsOrEmpty().forEach(deletion -> contests.delete(batch, deletion.externalId()));
        contests.settle(batch);
        batches.finish(batch, request.typesOrEmpty());

        return new SyncApi.SyncBatchResponse(
                batch.created,
                batch.updated,
                batch.unchanged,
                batch.deleted,
                batch.merged,
                batch.attached,
                batch.skipped);
    }
}
