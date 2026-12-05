package app.relentless.sync;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Request and response shapes for {@code /api/v1/sync}. */
public final class SyncApi {

    static final String TYPE_KEY = "^[a-zA-Z][a-zA-Z0-9]{0,39}$";
    static final String ERROR_CODE = "^[a-z][a-z0-9_]{0,59}$";
    static final int MAX_ID = 200;
    static final int MAX_ORIGIN = 200;
    static final int MAX_RECORDS = 2000;
    static final int MAX_SAMPLES = 20000;

    private SyncApi() {}

    /**
     * A batch of records read from Health Connect on the phone (FR-DEV-03, FR-DEV-04). Sending the
     * same batch again changes nothing: every record is matched on its Health Connect id, and one
     * whose version hasn't changed is skipped. Every list may be left out.
     *
     * @param days Health Connect's daily totals, which remove the overlap between apps (FR-DEV-06)
     * @param heartRateSamples raw samples; those older than sync.hrRawRetentionDays are dropped
     * @param deletions records deleted in Health Connect since the last sync
     * @param types where each type's read got to: its new changes token, or the error that stopped it
     */
    public record SyncBatchRequest(
            @Size(max = MAX_RECORDS) List<@Valid @NotNull DeviceDayTotals> days,
            @Size(max = MAX_RECORDS) List<@Valid @NotNull ExerciseRecord> exercises,
            @Size(max = MAX_RECORDS) List<@Valid @NotNull MeasurementRecord> measurements,
            @Size(max = MAX_RECORDS) List<@Valid @NotNull SleepRecord> sleep,
            @Size(max = MAX_RECORDS) List<@Valid @NotNull HeartRateDay> heartRateDays,
            @Size(max = MAX_SAMPLES) List<@Valid @NotNull HeartRateSample> heartRateSamples,
            @Size(max = MAX_RECORDS) List<@Valid @NotNull Deletion> deletions,
            @Size(max = 40) List<@Valid @NotNull TypeReport> types) {

        List<DeviceDayTotals> daysOrEmpty() {
            return days == null ? List.of() : days;
        }

        List<ExerciseRecord> exercisesOrEmpty() {
            return exercises == null ? List.of() : exercises;
        }

        List<MeasurementRecord> measurementsOrEmpty() {
            return measurements == null ? List.of() : measurements;
        }

        List<SleepRecord> sleepOrEmpty() {
            return sleep == null ? List.of() : sleep;
        }

        List<HeartRateDay> heartRateDaysOrEmpty() {
            return heartRateDays == null ? List.of() : heartRateDays;
        }

        List<HeartRateSample> heartRateSamplesOrEmpty() {
            return heartRateSamples == null ? List.of() : heartRateSamples;
        }

        List<Deletion> deletionsOrEmpty() {
            return deletions == null ? List.of() : deletions;
        }

        List<TypeReport> typesOrEmpty() {
            return types == null ? List.of() : types;
        }
    }

    /**
     * A day's totals from Health Connect's aggregates, in the phone's timezone. Leave out a type that
     * is off or had no data.
     *
     * @param asOf when they were read: for today, the totals so far
     * @param stepsByHour 24 hourly totals from midnight
     * @param activeKcal from active-calorie records only, where an app shares them; otherwise left out
     *     and worked out from total minus basal
     * @param dataOrigins the apps that contributed
     * @param apps each app's own totals for the day, from a phone that leaves choosing to the server:
     *     then the figures above are left out, and for each type the app with the largest total counts
     *     (FR-DEV-06, D74). A phone from before sends the figures above, already chosen.
     */
    public record DeviceDayTotals(
            @NotNull LocalDate date,
            @NotNull Instant asOf,
            @Min(0) @Max(200_000) Integer steps,
            @Size(min = 24, max = 24) List<@NotNull @Min(0) @Max(100_000) Integer> stepsByHour,
            @DecimalMin("0") @DecimalMax("50000") Double totalKcal,
            @DecimalMin("0") @DecimalMax("50000") Double activeKcal,
            @DecimalMin("0") @DecimalMax("1000000") Double distanceM,
            @DecimalMin("0") @DecimalMax("10000") Double floors,
            @Size(max = 10) List<@NotBlank @Size(max = MAX_ORIGIN) String> dataOrigins,
            @Size(max = 20) List<@Valid @NotNull AppDayTotals> apps) {

        /** A phone's totals as before, already chosen. */
        public DeviceDayTotals(
                LocalDate date,
                Instant asOf,
                Integer steps,
                List<Integer> stepsByHour,
                Double totalKcal,
                Double activeKcal,
                Double distanceM,
                Double floors,
                List<String> dataOrigins) {
            this(date, asOf, steps, stepsByHour, totalKcal, activeKcal, distanceM, floors, dataOrigins, null);
        }
    }

    /**
     * One app's totals for a day. Leave out a type it recorded none of.
     *
     * @param dataOrigin the app; left out when the hub doesn't say
     * @param stepsByHour its 24 hourly step totals from midnight
     */
    public record AppDayTotals(
            @Size(max = MAX_ORIGIN) String dataOrigin,
            @Min(0) @Max(200_000) Integer steps,
            @Size(min = 24, max = 24) List<@NotNull @Min(0) @Max(100_000) Integer> stepsByHour,
            @DecimalMin("0") @DecimalMax("50000") Double totalKcal,
            @DecimalMin("0") @DecimalMax("50000") Double activeKcal,
            @DecimalMin("0") @DecimalMax("1000000") Double distanceM,
            @DecimalMin("0") @DecimalMax("10000") Double floors) {}

    /**
     * An exercise session, with figures Health Connect aggregated over its time.
     *
     * @param version changes when the record does: its last-modified time
     * @param exerciseType Health Connect's type, such as STRENGTH_TRAINING
     * @param activeKcal from active-calorie records only, as for days
     */
    public record ExerciseRecord(
            @NotBlank @Size(max = MAX_ID) String externalId,
            @NotBlank @Size(max = 100) String version,
            @NotNull Instant startAt,
            @NotNull Instant endAt,
            @NotBlank @Size(max = 60) String exerciseType,
            @Size(max = 200) String title,
            @DecimalMin("0") @DecimalMax("20000") Double totalKcal,
            @DecimalMin("0") @DecimalMax("20000") Double activeKcal,
            @DecimalMin("0") @DecimalMax("1000000") Double distanceM,
            @Min(20) @Max(260) Integer minHeartRate,
            @DecimalMin("20") @DecimalMax("260") Double avgHeartRate,
            @Min(20) @Max(260) Integer maxHeartRate,
            @Size(max = MAX_ORIGIN) String dataOrigin,
            @Size(max = MAX_ORIGIN) String device) {}

    /**
     * One reading of a type stored as a measurement, in the registry's unit for it.
     *
     * @param recordType the type's key, such as weight
     * @param value systolic, for blood pressure
     * @param value2 diastolic, for blood pressure only
     */
    public record MeasurementRecord(
            @NotNull @Pattern(regexp = TYPE_KEY) String recordType,
            @NotBlank @Size(max = MAX_ID) String externalId,
            @NotBlank @Size(max = 100) String version,
            @NotNull Instant at,

            @NotNull @DecimalMin("-100") @DecimalMax("100000")
            Double value,

            @DecimalMin("0") @DecimalMax("1000") Double value2,
            @Size(max = MAX_ORIGIN) String dataOrigin,
            @Size(max = MAX_ORIGIN) String device) {}

    /** A sleep session with its stages. */
    public record SleepRecord(
            @NotBlank @Size(max = MAX_ID) String externalId,
            @NotBlank @Size(max = 100) String version,
            @NotNull Instant startAt,
            @NotNull Instant endAt,
            @Size(max = 500) List<@Valid @NotNull SleepStage> stages,
            @Size(max = MAX_ORIGIN) String dataOrigin,
            @Size(max = MAX_ORIGIN) String device) {}

    /** @param stage awake, light, deep, rem, sleeping, outOfBed, awakeInBed or unknown */
    public record SleepStage(
            @NotNull @Pattern(regexp = "^(awake|light|deep|rem|sleeping|outOfBed|awakeInBed|unknown)$")
            String stage,

            @NotNull Instant startAt,
            @NotNull Instant endAt) {}

    /** A day's heart rate, summarised on the phone from every sample of the day. */
    public record HeartRateDay(
            @NotNull LocalDate date,
            @Min(20) @Max(260) Integer minBpm,
            @DecimalMin("20") @DecimalMax("260") Double avgBpm,
            @Min(20) @Max(260) Integer maxBpm,
            @Min(0) int samples,
            Instant lastSampleAt) {}

    public record HeartRateSample(
            @NotNull Instant at, @Min(20) @Max(260) int bpm) {}

    /** A record deleted in Health Connect (FR-DEV-04): what it became is deleted too. */
    public record Deletion(@NotBlank @Size(max = MAX_ID) String externalId) {}

    /**
     * Where a type's read got to.
     *
     * @param changeToken the token to read changes from next time; left out to keep the one held
     * @param error a short code, such as rate_limited, if the read failed; never a message
     */
    public record TypeReport(
            @NotNull @Pattern(regexp = TYPE_KEY) String recordType,
            @Size(max = 2000) String changeToken,
            @Pattern(regexp = ERROR_CODE) String error) {}

    /**
     * What a batch did.
     *
     * @param merged device readings merged with a measurement logged by hand, or that lost to
     *     another app's reading taken soon after (FR-DEV-06)
     * @param attached watch sessions attached to a workout logged in the app
     * @param skipped records of types that are off or not imported
     */
    public record SyncBatchResponse(
            int created, int updated, int unchanged, int deleted, int merged, int attached, int skipped) {}

    /**
     * Where syncing stands with one hub (FR-DEV-07, FR-DEV-12).
     *
     * @param hub the hub this is the status of
     * @param lastSyncedAt the latest successful sync of any type; null if never
     * @param syncedMeasurementTypes measurement types that arrive from a device, which get no
     *     measurement reminder (FR-DEV-09); the app's reminders skip them
     * @param backgroundIntervalMinutes how often to sync in the background (a setting)
     * @param historyDays how far back the first sync reads (a setting)
     * @param hrRawRetentionDays how long raw heart-rate samples are kept; 0 sends none
     */
    public record SyncStatus(
            Hub hub,
            @Schema(nullable = true) Instant lastSyncedAt,
            int registryVersion,
            List<TypeStatus> types,
            List<String> syncedMeasurementTypes,
            int backgroundIntervalMinutes,
            int historyDays,
            int hrRawRetentionDays) {}

    /**
     * One data type: its registry entry and where it stands.
     *
     * @param record the hub's own name for it: a Health Connect record type, such as {@code
     *     StepsRecord}, or an Apple Health type, such as {@code HKQuantityTypeIdentifierStepCount}
     * @param health OFF, OK, WAITING (on if shared, and nothing has arrived yet), NO_DATA, STALE (it
     *     usually arrives and hasn't lately) or ERROR
     * @param ignored the type is STALE and the user chose to ignore it until newer data arrives, so it
     *     doesn't warn (FR-DEV-07)
     * @param quietAfterHours how long without data makes it STALE: the registry's, or learned from its
     *     rhythm; null when it's never called stale
     * @param sources the devices and apps that sent it in the last 90 days, newest first
     * @param lastArrivedAt when the newest record of this type ended
     * @param count records synced; days, for daily totals and heart rate
     * @param countLast7Days of those, how many from the last seven days
     * @param changeToken where the next read starts; null to read the history
     */
    public record TypeStatus(
            String key,
            String record,
            StoredAs storedAs,
            Aggregation aggregation,
            DefaultState defaultState,
            boolean enabled,
            boolean importable,
            boolean claudeSees,
            @Schema(nullable = true) Integer retentionDays,
            @Schema(nullable = true) String unit,
            @Schema(nullable = true) String measurementType,
            TypeHealth health,
            @Schema(nullable = true) Instant lastSyncedAt,
            @Schema(nullable = true) Instant lastArrivedAt,
            long count,
            long countLast7Days,
            @Schema(nullable = true) String lastError,
            @Schema(nullable = true) Instant lastErrorAt,
            @Schema(nullable = true) String changeToken,
            boolean ignored,
            @Schema(nullable = true) Integer quietAfterHours,
            List<TypeSource> sources) {}

    /**
     * A device or app that sent a type (FR-DEV-05, FR-DEV-07), as Health Connect names them.
     *
     * @param device the device's model; null when Health Connect doesn't say
     * @param app the package of the app that wrote it; null when Health Connect doesn't say
     * @param firstArrivedAt when its first record of the type in the last 90 days started, so a device
     *     that took over from another can be told from one that sent it all along
     * @param lastArrivedAt when its newest record of the type ended
     * @param name what to call it: the device's friendly name where Health Connect names a device, else
     *     the app's, from {@code sync/source-names.yml}; the model or package when none is known
     */
    public record TypeSource(
            @Schema(nullable = true) String device,
            @Schema(nullable = true) String app,
            Instant firstArrivedAt,
            Instant lastArrivedAt,
            @Schema(nullable = true) String name) {}

    /** @param types the keys of quiet types to ignore until newer data arrives */
    public record IgnoreQuietTypesRequest(
            @NotNull @Size(min = 1, max = 50) List<@NotBlank String> types) {}

    /** @param enabled null puts the type back to its default */
    public record UpdateSyncTypeRequest(Boolean enabled) {}

    /**
     * What disconnecting removed (FR-DEV-08).
     *
     * @param deletedRecords synced records whose data was deleted; 0 when the data was kept
     */
    public record DisconnectResponse(boolean dataDeleted, int deletedRecords) {}

    /**
     * Each day's sleep, heart rate and steps hour by hour from Health Connect, as daily summaries:
     * never raw samples (FR-DEV-02). A day with none of them is left out.
     */
    public record DeviceDailySummaries(List<DeviceDailySummary> days) {}

    /**
     * @param sleep the sleep that ended that day; null if none, or sleep is off
     * @param heartRate null if none, or heart rate is off
     * @param stepsByHour 24 hourly totals from local midnight; the day's total is its device activity
     *     entry. Null if none, or steps are off
     */
    public record DeviceDailySummary(
            LocalDate date,
            @Schema(nullable = true) SleepSummary sleep,
            @Schema(nullable = true) HeartRateSummary heartRate,
            @Schema(nullable = true) List<Integer> stepsByHour) {}

    /**
     * @param asleepMinutes time asleep: the stages that aren't awake or out of bed, or the whole session
     *     when it has no stages
     * @param inBedMinutes from the start of the first session to the end of the last, less any gaps
     * @param deepMinutes null when the sessions have no stages; likewise light, REM and awake
     */
    public record SleepSummary(
            int sessions,
            Instant startAt,
            Instant endAt,
            int asleepMinutes,
            int inBedMinutes,
            @Schema(nullable = true) Integer deepMinutes,
            @Schema(nullable = true) Integer lightMinutes,
            @Schema(nullable = true) Integer remMinutes,
            @Schema(nullable = true) Integer awakeMinutes) {}

    /** @param restingBpm from that day's resting heart rate record */
    public record HeartRateSummary(
            @Schema(nullable = true) Integer minBpm,
            @Schema(nullable = true) Double avgBpm,
            @Schema(nullable = true) Integer maxBpm,
            @Schema(nullable = true) Integer restingBpm,
            int samples) {}

    public enum TypeHealth {
        OFF,
        OK,
        WAITING,
        NO_DATA,
        STALE,
        ERROR
    }
}
