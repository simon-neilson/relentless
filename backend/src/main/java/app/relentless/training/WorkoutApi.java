package app.relentless.training;

import app.relentless.sessions.SessionCatalog.SetRecord;
import app.relentless.sessions.SessionCategoriesApi.SessionCategoryPrompt;
import app.relentless.user.WeightUnit;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Request and response shapes for {@code /api/v1/workouts}, {@code /api/v1/sets} and {@code
 * /api/v1/training}. Loads are in kg. "Entered" is what you type; "counted" follows the exercise's
 * weight rule (FR-TRN-22) and is what volume, pace and records use.
 */
public final class WorkoutApi {

    private WorkoutApi() {}

    /**
     * The whole live-session overview (FR-TRN-08, FR-TRN-11), or a finished session with its
     * summary (FR-TRN-13).
     *
     * @param weekNo the block week; null for a session outside a block
     * @param volume today's volume so far, from completed sets that count
     * @param previousVolume the previous same session's volume: the one to beat; null if none
     * @param previousSessionId that session, normally last week's
     * @param prompts lines its type shows while it runs, each every so many minutes (FR-NOT-05); none
     *     once it's finished
     * @param pace today against the same sets last time
     * @param beatPrevious today's volume has passed the previous session's
     * @param summary set once the session is finished
     */
    public record WorkoutView(
            UUID id,
            String name,
            @Schema(nullable = true) UUID blockId,
            @Schema(nullable = true) Integer weekNo,
            @Schema(nullable = true) UUID sessionTemplateId,
            @Schema(nullable = true) UUID sessionTypeId,
            WorkoutStatus status,
            Instant startedAt,
            @Schema(nullable = true) Instant endedAt,
            LocalDate occurredOn,
            String notes,
            BigDecimal volume,
            @Schema(nullable = true) BigDecimal previousVolume,
            @Schema(nullable = true) UUID previousSessionId,
            Pace pace,
            boolean beatPrevious,
            int setsDone,
            int setsPlanned,
            List<ExerciseView> exercises,
            @Schema(nullable = true) Summary summary,
            List<SessionCategoryPrompt> prompts) {}

    /**
     * @param today today's volume for the sets that have a counterpart last time
     * @param last last time's volume for those same sets
     * @param percent today against last, e.g. 15.3; null when nothing can be compared yet
     */
    public record Pace(
            BigDecimal today,
            BigDecimal last,
            @Schema(nullable = true) Double percent) {}

    /**
     * One exercise card.
     *
     * @param id this session's entry for the exercise (not the library exercise)
     * @param baseLoad the fixed base, in {@code weightUnit}
     * @param weightStep what the − and + buttons move by, in {@code weightUnit}: learned from your
     *     sets when {@code weightStepLearned}, otherwise the exercise's own step (FR-TRN-27)
     * @param weightUnit the unit its weights are entered in: its own, else the gym-weights default
     *     (FR-TRN-49). Volumes and counted loads are in kg
     * @param restSeconds the exercise's planned rest, for sets with nothing learned
     * @param plannedSets how many sets: as many as last time, or the template's the first time
     * @param muscles the primary muscles' names, for the card's subtitle
     * @param swapped a different exercise from the template's, for this session only
     * @param unplanned added during the session
     * @param volume today's volume on this exercise
     * @param previousVolume this exercise's volume last time it was done; null if never
     * @param lastTime every set from the last time, for the "Up next" preview
     * @param sets one row per set: done, current or still to do
     * @param records what each set records (FR-TRN-40); the live session shows a control for each
     * @param unit the unit of a number it records, such as a score; null if none
     * @param targetSeconds what each set aims for, where it records a time; null if nothing's set
     * @param targetMeters the same for a distance
     * @param targetCount the same for a count
     * @param notes the exercise's own note, pinned on its card in a session (FR-TRN-08); empty if none
     * @param barLoad the bar it's loaded on, in {@code weightUnit}, for the plate calculator
     *     (FR-TRN-20); null until set
     * @param warmupSets how many of its first sets are warm-ups planned before the working sets
     *     (FR-TRN-20); those still to do have the kind {@code WARMUP}
     * @param restAfter the default for its sets' Rest tick (FR-TRN-10): the block's "Rest after each
     *     set", and off for an exercise in a superset that isn't the group's last
     */
    public record ExerciseView(
            UUID id,
            int ord,
            UUID exerciseId,
            String name,
            Equipment equipment,
            WeightRule weightRule,
            @Schema(nullable = true) BigDecimal baseLoad,
            BigDecimal weightStep,
            boolean weightStepLearned,
            List<String> muscles,
            int repMin,
            int repMax,
            int restSeconds,
            boolean supersetWithNext,
            boolean swapped,
            boolean unplanned,
            int plannedSets,
            int setsDone,
            BigDecimal volume,
            @Schema(nullable = true) BigDecimal previousVolume,
            Pace pace,
            List<LastSet> lastTime,
            List<SetView> sets,
            List<SetRecord> records,
            @Schema(nullable = true) String unit,
            @Schema(nullable = true) Integer targetSeconds,
            @Schema(nullable = true) BigDecimal targetMeters,
            @Schema(nullable = true) Integer targetCount,
            WeightUnit weightUnit,
            String notes,
            @Schema(nullable = true) BigDecimal barLoad,
            int warmupSets,
            boolean restAfter) {}

    /**
     * A set from last time; each quantity null when its exercise doesn't record it (FR-TRN-40).
     *
     * @param loadEntered in kg; {@code enteredAmount} is the weight as typed, in {@code enteredUnit}
     */
    public record LastSet(
            int setNo,
            SetKind kind,
            @Schema(nullable = true) BigDecimal loadEntered,
            @Schema(nullable = true) BigDecimal loadCounted,
            @Schema(nullable = true) Integer reps,
            @Schema(nullable = true) Integer durationSeconds,
            @Schema(nullable = true) BigDecimal distanceMeters,
            @Schema(nullable = true) Integer count,
            @Schema(nullable = true) BigDecimal value,
            @Schema(nullable = true) BigDecimal enteredAmount,
            WeightUnit enteredUnit) {}

    /**
     * One set row.
     *
     * @param id null while the set is still to do
     * @param kind as logged; for a set still to do, {@code WARMUP} when it's a warm-up planned before the
     *     working sets (FR-TRN-20), else null
     * @param restSeconds the rest after this set: as recorded once done, otherwise the rest after the
     *     same set last time, else the exercise's (FR-TRN-27)
     * @param last the same set last time ("98.2 × 7"); null if there wasn't one
     * @param volumeChange today's volume for the set minus last time's; null until done or with no
     *     counterpart
     * @param suggestion the suggested weight and reps (FR-TRN-09); kept on a done set as it was.
     *     Only for an exercise of weight and reps (FR-TRN-40)
     * @param durationSeconds the time it recorded; null if its exercise records none. The same for
     *     distanceMeters, count and value
     * @param loadEntered in kg, like loadCounted
     * @param enteredAmount the weight as typed, in {@code enteredUnit}: show this, never a conversion
     *     (FR-TRN-49). Null until done, or when the set records no weight
     * @param heartRateAvg the average heart rate over the set, measured by the watch app
     *     (FR-WATCH-08); null without. The same for heartRateMax, the highest
     * @param restOff its Rest tick is off (FR-TRN-10): as logged once done, otherwise as the set before
     *     it in the exercise, else the exercise's default. restSeconds is then the length kept for
     *     when it's back on
     * @param version a logged set's version, which goes up with every change to it (FR-SYNC-02);
     *     send it back as expectedVersion with a change. Null for a set not logged yet
     */
    public record SetView(
            int setNo,
            @Schema(nullable = true) UUID id,
            boolean done,
            @Schema(nullable = true) SetKind kind,
            @Schema(nullable = true) BigDecimal loadEntered,
            @Schema(nullable = true) BigDecimal loadCounted,
            @Schema(nullable = true) BigDecimal bodyweightUsed,
            @Schema(nullable = true) Integer reps,
            @Schema(nullable = true) BigDecimal rpe,
            String notes,
            @Schema(nullable = true) Instant completedAt,
            int restSeconds,
            @Schema(nullable = true) LastSet last,
            @Schema(nullable = true) BigDecimal volumeChange,
            @Schema(nullable = true) SuggestionView suggestion,
            @Schema(nullable = true) Integer durationSeconds,
            @Schema(nullable = true) BigDecimal distanceMeters,
            @Schema(nullable = true) Integer count,
            @Schema(nullable = true) BigDecimal value,
            @Schema(nullable = true) BigDecimal enteredAmount,
            @Schema(nullable = true) WeightUnit enteredUnit,
            @Schema(nullable = true) Integer heartRateAvg,
            @Schema(nullable = true) Integer heartRateMax,
            boolean restOff,
            @Schema(nullable = true) Long version) {}

    /**
     * @param load in kg
     * @param amount the same weight in the exercise's unit, for the steppers (FR-TRN-49)
     * @param basis {@code LAST_TIME}, {@code EARLIER_TODAY}, {@code START_LOAD} or {@code NONE}
     */
    public record SuggestionView(
            @Schema(nullable = true) BigDecimal load,
            @Schema(nullable = true) Integer reps,
            String basis,
            @Schema(nullable = true) BigDecimal amount) {}

    /**
     * The finished session (FR-TRN-13, FR-TRN-14).
     *
     * @param percentChange total volume against the previous same session; null if none, or when
     *     neither direction is better for its type (FR-TRN-40)
     * @param quantities its sets added up by time, distance and count
     * @param headline its type's headline total, worked out from its sets; null if none
     * @param activeKcal recorded as an activity entry for the day
     * @param activityEntryId null until M4's activity entries are wired in
     * @param blockComplete this session completed its block (FR-TRN-21)
     * @param heartRateAvg the session's average heart rate, measured by the watch app (FR-WATCH-08);
     *     null without. The same for heartRateMax, the highest
     */
    public record Summary(
            long durationMinutes,
            int sets,
            @Schema(nullable = true) Double percentChange,
            List<ExerciseTotal> byExercise,
            List<RecordView> records,
            @Schema(nullable = true) Integer activeKcal,
            @Schema(nullable = true) KcalSource kcalSource,
            @Schema(nullable = true) UUID activityEntryId,
            boolean blockComplete,
            SetTotals quantities,
            @Schema(nullable = true) SessionHeadline headline,
            @Schema(nullable = true) Integer heartRateAvg,
            @Schema(nullable = true) Integer heartRateMax) {}

    /** A session's sets added up by quantity (FR-TRN-40): their time, distance and count. */
    public record SetTotals(int seconds, BigDecimal meters, int count) {}

    /**
     * The session type's headline total (FR-TRN-40): what targets and "beat last time" use.
     *
     * @param previousValue the previous same session's; null when there's none or nothing to compare
     * @param better MORE, LESS or NEITHER; with NEITHER there's no comparison and no record
     */
    public record SessionHeadline(
            String key,
            String name,
            String unit,
            BigDecimal value,
            @Schema(nullable = true) BigDecimal previousValue,
            String better) {}

    public record ExerciseTotal(
            UUID exerciseId,
            String name,
            BigDecimal volume,
            @Schema(nullable = true) BigDecimal previousVolume,
            @Schema(nullable = true) Double percentChange) {}

    /**
     * @param exerciseId null for a session-volume record
     * @param value the load, estimated one-rep max or volume in kg; for most reps, the reps
     * @param atLoad for most reps at a load: that load
     * @param previousValue the record it beat
     */
    public record RecordView(
            RecordKind kind,
            @Schema(nullable = true) UUID exerciseId,
            @Schema(nullable = true) String exerciseName,
            BigDecimal value,
            @Schema(nullable = true) BigDecimal atLoad,
            @Schema(nullable = true) BigDecimal previousValue,
            @Schema(nullable = true) UUID setId,
            Instant achievedAt) {}

    /**
     * The coach's burn estimates made for finished sessions (FR-TRN-14).
     *
     * @param estimated sessions given the coach's estimate just now
     * @param remaining sessions still waiting, to ask again for
     */
    public record SessionBurnsResponse(int estimated, int remaining) {}

    /**
     * The coach's burn estimates being worked through on the server (FR-TRN-14).
     *
     * @param running whether the server it reached is working through them now
     * @param remaining finished sessions still waiting for the coach's estimate
     */
    public record SessionBurnsStatus(boolean running, int remaining) {}

    /** Finished sessions, newest first. */
    public record WorkoutsResponse(List<WorkoutItem> workouts) {}

    /** @param sessionTypeId its session type; one from before types is what Train always was */
    public record WorkoutItem(
            UUID id,
            String name,
            @Schema(nullable = true) Integer weekNo,
            WorkoutStatus status,
            LocalDate occurredOn,
            Instant startedAt,
            @Schema(nullable = true) Instant endedAt,
            @Schema(nullable = true) BigDecimal volume,
            @Schema(nullable = true) BigDecimal previousVolume,
            @Schema(nullable = true) Integer activeKcal,
            @Schema(nullable = true) UUID sessionTypeId) {}

    /**
     * The next session in the active block (FR-TRN-07, SPEC §5.6 program cursor).
     *
     * @param sessionTemplateId null when there is no active block, or it is complete
     * @param volumeToBeat the previous same session's volume
     * @param blockComplete every week's sessions are done (FR-TRN-21)
     * @param activeWorkoutId a session already under way, to go back to
     */
    public record NextSession(
            @Schema(nullable = true) UUID blockId,
            @Schema(nullable = true) String blockName,
            @Schema(nullable = true) Integer weekNo,
            @Schema(nullable = true) Integer weeks,
            @Schema(nullable = true) UUID sessionTemplateId,
            @Schema(nullable = true) String name,
            int exercises,
            int sets,
            @Schema(nullable = true) BigDecimal volumeToBeat,
            @Schema(nullable = true) UUID previousSessionId,
            boolean blockComplete,
            @Schema(nullable = true) UUID activeWorkoutId) {}

    /** Suggestions for the sets still to do in a session (FR-TRN-09). */
    @Schema(name = "SetSuggestionsResponse")
    public record SuggestionsResponse(List<SetSuggestion> suggestions) {}

    public record SetSuggestion(UUID workoutExerciseId, int setNo, SuggestionView suggestion) {}

    /**
     * Starts a session (FR-TRN-07).
     *
     * @param id made on the phone, so a session started offline syncs once (FR-TRN-15)
     * @param sessionTemplateId the session to do; leave out for a free session, and give a name
     * @param weekNo leave out to follow the block's cursor
     * @param startedAt leave out for now; set it to back-date
     * @param exerciseIds ids for the template's exercises, in order, made on the phone so sets logged
     *     before a session started offline reaches the server can refer to them (FR-TRN-15)
     */
    public record StartWorkoutRequest(
            UUID id,
            UUID sessionTemplateId,
            @Size(min = 1, max = 40) String name,
            @Min(1) @Max(12) Integer weekNo,
            Instant startedAt,
            @Schema(nullable = true) List<UUID> exerciseIds,
            UUID sessionTypeId) {

        public StartWorkoutRequest(
                UUID id,
                UUID sessionTemplateId,
                String name,
                Integer weekNo,
                Instant startedAt,
                List<UUID> exerciseIds) {
            this(id, sessionTemplateId, name, weekNo, startedAt, exerciseIds, null);
        }
    }

    /** Changes the fields that are present: rename, re-time or back-date, notes. */
    public record UpdateWorkoutRequest(
            @Size(min = 1, max = 40) String name,
            Instant startedAt,
            Instant endedAt,
            @Size(max = 1000) String notes,
            UUID sessionTypeId) {}

    /**
     * @param endedAt leave out for now
     * @param totals figures for the session type's recorded totals, by key, such as how many records
     *     a money check-in reviewed (FR-TRN-39, FR-MON-13); none if left out
     * @param wearKcal the burn the watch app measured for the session, its total (FR-WATCH-08): one
     *     more device measure, compared with the others and never added to them (FR-TRN-14)
     * @param heartRateAvg the session's average heart rate, from the watch app; heartRateMax its
     *     highest
     */
    public record FinishWorkoutRequest(
            Instant endedAt,
            @Schema(nullable = true) @Nullable Map<String, @NotNull @DecimalMin("0") BigDecimal> totals,

            @Schema(nullable = true) @Nullable @Min(0) @Max(10000)
            Integer wearKcal,

            @Schema(nullable = true) @Nullable @Min(20) @Max(250)
            Integer heartRateAvg,

            @Schema(nullable = true) @Nullable @Min(20) @Max(250)
            Integer heartRateMax) {

        public FinishWorkoutRequest(Instant endedAt, Map<String, BigDecimal> totals) {
            this(endedAt, totals, null, null, null);
        }
    }

    /**
     * Logs a set, or replaces it when the id is already known: safe to resend after being offline.
     *
     * @param id made on the phone
     * @param bodyweightKg for bodyweight-based rules, when the app knows it; otherwise the day's
     *     weigh-in or trend weight is used
     * @param completedAt leave out for now
     * @param restSecondsActual the rest after this set, as its timer was set (FR-TRN-27)
     * @param loadEntered required when the exercise records a weight, ignored otherwise; the same
     *     for reps, durationSeconds (time), distanceMeters (distance), count and value (a number in
     *     the exercise's unit) (FR-TRN-40)
     * @param unit the unit loadEntered is typed in, kept with the set (FR-TRN-49); kg when absent
     * @param heartRateAvg the average heart rate over the set, from the watch app (FR-WATCH-08);
     *     heartRateMax its highest
     * @param restOff its Rest tick was off (FR-TRN-10): no rest is recorded, whatever
     *     restSecondsActual says
     * @param expectedVersion when this logs over a set already logged, the version the change was
     *     made from: if the set has moved on since, the answer is 409 {@code CHANGED_ELSEWHERE}
     *     (FR-SYNC-05). Leave out to log over it whatever its version
     */
    public record LogSetRequest(
            UUID id,
            @NotNull UUID workoutExerciseId,
            @NotNull @Min(1) @Max(30) Integer setNo,
            SetKind kind,
            @DecimalMin("0") @DecimalMax("9999") BigDecimal loadEntered,
            @Min(0) @Max(200) Integer reps,
            @DecimalMin("1") @DecimalMax("10") BigDecimal rpe,
            @Size(max = 300) String notes,
            Instant completedAt,
            @Min(0) @Max(3600) Integer restSecondsActual,
            @DecimalMin("20") @DecimalMax("400") BigDecimal bodyweightKg,
            @Min(0) @Max(86400) Integer durationSeconds,
            @DecimalMin("0") @DecimalMax("1000000") BigDecimal distanceMeters,
            @Min(0) @Max(100000) Integer count,
            @DecimalMin("-99999999") @DecimalMax("99999999") BigDecimal value,
            @Schema(nullable = true) @Nullable WeightUnit unit,

            @Schema(nullable = true) @Nullable @Min(20) @Max(250)
            Integer heartRateAvg,

            @Schema(nullable = true) @Nullable @Min(20) @Max(250)
            Integer heartRateMax,

            @Schema(nullable = true) @Nullable Boolean restOff,

            @Schema(nullable = true) @Nullable Long expectedVersion) {

        public LogSetRequest(
                UUID id,
                UUID workoutExerciseId,
                Integer setNo,
                SetKind kind,
                BigDecimal loadEntered,
                Integer reps,
                BigDecimal rpe,
                String notes,
                Instant completedAt,
                Integer restSecondsActual,
                BigDecimal bodyweightKg,
                Integer durationSeconds,
                BigDecimal distanceMeters,
                Integer count,
                BigDecimal value,
                WeightUnit unit,
                Integer heartRateAvg,
                Integer heartRateMax,
                Boolean restOff) {
            this(
                    id,
                    workoutExerciseId,
                    setNo,
                    kind,
                    loadEntered,
                    reps,
                    rpe,
                    notes,
                    completedAt,
                    restSecondsActual,
                    bodyweightKg,
                    durationSeconds,
                    distanceMeters,
                    count,
                    value,
                    unit,
                    heartRateAvg,
                    heartRateMax,
                    restOff,
                    null);
        }

        public LogSetRequest(
                UUID id,
                UUID workoutExerciseId,
                Integer setNo,
                SetKind kind,
                BigDecimal loadEntered,
                Integer reps,
                BigDecimal rpe,
                String notes,
                Instant completedAt,
                Integer restSecondsActual,
                BigDecimal bodyweightKg,
                Integer durationSeconds,
                BigDecimal distanceMeters,
                Integer count,
                BigDecimal value,
                WeightUnit unit,
                Integer heartRateAvg,
                Integer heartRateMax) {
            this(
                    id,
                    workoutExerciseId,
                    setNo,
                    kind,
                    loadEntered,
                    reps,
                    rpe,
                    notes,
                    completedAt,
                    restSecondsActual,
                    bodyweightKg,
                    durationSeconds,
                    distanceMeters,
                    count,
                    value,
                    unit,
                    heartRateAvg,
                    heartRateMax,
                    null,
                    null);
        }

        public LogSetRequest(
                UUID id,
                UUID workoutExerciseId,
                Integer setNo,
                SetKind kind,
                BigDecimal loadEntered,
                Integer reps,
                BigDecimal rpe,
                String notes,
                Instant completedAt,
                Integer restSecondsActual,
                BigDecimal bodyweightKg,
                Integer durationSeconds,
                BigDecimal distanceMeters,
                Integer count,
                BigDecimal value) {
            this(
                    id,
                    workoutExerciseId,
                    setNo,
                    kind,
                    loadEntered,
                    reps,
                    rpe,
                    notes,
                    completedAt,
                    restSecondsActual,
                    bodyweightKg,
                    durationSeconds,
                    distanceMeters,
                    count,
                    value,
                    null,
                    null,
                    null,
                    null,
                    null);
        }
    }

    /**
     * Changes the fields that are present.
     *
     * @param rpe how hard the set was, as RPE (FR-TRN-12): RIR is entered as 10 minus the reps left
     * @param clearRpe true takes the set's effort off; rpe is then ignored
     * @param restSecondsActual the rest after this set, when its timer is changed (FR-TRN-27)
     * @param loadEntered in {@code unit} when given, else in the unit the set was typed in
     * @param unit the unit the weight is in (FR-TRN-49). Given without loadEntered, it relabels the
     *     set: the number stays and the unit changes (66 kg becomes 66 lb)
     * @param expectedVersion the set's version the change was made from: if it has moved on since,
     *     the answer is 409 {@code CHANGED_ELSEWHERE} (FR-SYNC-05). Leave out to change it whatever
     *     its version
     */
    public record UpdateSetRequest(
            SetKind kind,
            @DecimalMin("0") @DecimalMax("9999") BigDecimal loadEntered,
            @Min(0) @Max(200) Integer reps,
            @DecimalMin("1") @DecimalMax("10") BigDecimal rpe,
            Boolean clearRpe,
            @Size(max = 300) String notes,
            @Min(0) @Max(3600) Integer restSecondsActual,
            @DecimalMin("20") @DecimalMax("400") BigDecimal bodyweightKg,
            @Min(0) @Max(86400) Integer durationSeconds,
            @DecimalMin("0") @DecimalMax("1000000") BigDecimal distanceMeters,
            @Min(0) @Max(100000) Integer count,
            @DecimalMin("-99999999") @DecimalMax("99999999") BigDecimal value,
            @Schema(nullable = true) @Nullable WeightUnit unit,
            @Schema(nullable = true) @Nullable Long expectedVersion) {

        public UpdateSetRequest(
                SetKind kind,
                BigDecimal loadEntered,
                Integer reps,
                BigDecimal rpe,
                Boolean clearRpe,
                String notes,
                Integer restSecondsActual,
                BigDecimal bodyweightKg,
                Integer durationSeconds,
                BigDecimal distanceMeters,
                Integer count,
                BigDecimal value,
                WeightUnit unit) {
            this(
                    kind,
                    loadEntered,
                    reps,
                    rpe,
                    clearRpe,
                    notes,
                    restSecondsActual,
                    bodyweightKg,
                    durationSeconds,
                    distanceMeters,
                    count,
                    value,
                    unit,
                    null);
        }

        public UpdateSetRequest(
                SetKind kind,
                BigDecimal loadEntered,
                Integer reps,
                BigDecimal rpe,
                Boolean clearRpe,
                String notes,
                Integer restSecondsActual,
                BigDecimal bodyweightKg,
                Integer durationSeconds,
                BigDecimal distanceMeters,
                Integer count,
                BigDecimal value) {
            this(
                    kind,
                    loadEntered,
                    reps,
                    rpe,
                    clearRpe,
                    notes,
                    restSecondsActual,
                    bodyweightKg,
                    durationSeconds,
                    distanceMeters,
                    count,
                    value,
                    null,
                    null);
        }
    }

    /**
     * Adds an exercise the template didn't have (FR-TRN-12).
     *
     * @param id made on the phone
     * @param ord where it goes; leave out for the end
     */
    public record AddWorkoutExerciseRequest(
            UUID id,
            @NotNull UUID exerciseId,
            @Min(0) @Max(12) Integer sets,
            @Min(1) @Max(100) Integer repMin,
            @Min(1) @Max(100) Integer repMax,
            @Min(0) @Max(900) Integer restSeconds,
            @Min(0) @Max(49) Integer ord) {}

    /**
     * Changes an exercise for this session only: swap it, add or remove sets, change the range, the
     * rest or its place. The template stays as it is.
     */
    public record UpdateWorkoutExerciseRequest(
            UUID exerciseId,
            @Min(0) @Max(12) Integer plannedSets,
            @Min(0) @Max(12) Integer warmupSets,
            @Min(1) @Max(100) Integer repMin,
            @Min(1) @Max(100) Integer repMax,
            @Min(0) @Max(900) Integer restSeconds,
            @Min(0) @Max(49) Integer ord) {}

    /**
     * What was done of a clinician's plan since it was set or last reviewed, for the appointment
     * (FR-TRN-43): the plan, and each session of it, oldest first.
     *
     * @param since the day the plan was set or last reviewed; null when that isn't known
     * @param planned the plan's exercises, as it stands
     * @param sessions the finished sessions of it since then, at most the latest 60
     */
    public record PlanRecord(
            String name,
            BlockApi.ClinicianPlan plan,
            @Schema(nullable = true) LocalDate since,
            List<BlockApi.TemplateExerciseItem> planned,
            List<WorkoutView> sessions) {}
}
