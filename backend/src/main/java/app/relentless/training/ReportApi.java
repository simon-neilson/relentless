package app.relentless.training;

import app.relentless.sessions.SessionCatalog.SetRecord;
import app.relentless.user.WeightUnit;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Response shapes for {@code /api/v1/training/block-grid} and {@code /api/v1/training/reports}
 * (FR-TRN-16 to FR-TRN-19). Volumes are in kg of counted load; percentages are against the
 * previous same session, week or block, and null when there is nothing to compare with.
 */
public final class ReportApi {

    private ReportApi() {}

    /** Where a cell of the grid stands. */
    public enum CellStatus {
        DONE,
        LIVE,
        NOT_DONE
    }

    /**
     * The block grid (FR-TRN-16): weeks across, sessions and their exercises down.
     *
     * @param previousBlockId the block this one was copied from, for block against block
     * @param previousBlockVolume that block's total
     */
    public record BlockGrid(
            UUID blockId,
            String name,
            int weeks,
            BlockStatus status,
            List<GridSession> sessions,
            List<GridWeek> weekTotals,
            BigDecimal blockVolume,
            @Schema(nullable = true) UUID previousBlockId,
            @Schema(nullable = true) BigDecimal previousBlockVolume,
            @Schema(nullable = true) Double blockPercentChange,
            int sessionsDone,
            int sessionsPlanned) {}

    @Schema(name = "BlockGridSession")
    public record GridSession(
            UUID sessionTemplateId, String name, List<GridCell> cells, List<GridExercise> exercises) {}

    /**
     * One session in one week.
     *
     * @param previousVolume the previous same session's volume: the week before, or for week 1 the
     *     last block's
     * @param progress for a live session, its volume as a share of the previous one (0.27 is 27%)
     */
    public record GridCell(
            int week,
            CellStatus status,
            @Schema(nullable = true) UUID workoutId,
            @Schema(nullable = true) LocalDate occurredOn,
            @Schema(nullable = true) BigDecimal volume,
            @Schema(nullable = true) BigDecimal previousVolume,
            @Schema(nullable = true) Double percentChange,
            @Schema(nullable = true) Double progress) {}

    public record GridExercise(UUID exerciseId, String name, List<GridExerciseCell> cells) {}

    /** One exercise in one week: its sets (weight × reps), volume and change. */
    public record GridExerciseCell(
            int week,
            List<GridSet> sets,
            @Schema(nullable = true) BigDecimal volume,
            @Schema(nullable = true) BigDecimal previousVolume,
            @Schema(nullable = true) Double percentChange) {}

    /** A set in the grid: loadEntered in kg, and the weight as typed in its unit (FR-TRN-49). */
    public record GridSet(
            BigDecimal loadEntered, int reps, SetKind kind, BigDecimal enteredAmount, WeightUnit enteredUnit) {}

    public record GridWeek(
            int week,
            BigDecimal volume,
            @Schema(nullable = true) BigDecimal previousVolume,
            @Schema(nullable = true) Double percentChange,
            int sessionsDone,
            int sessionsPlanned) {}

    /**
     * An exercise over time (FR-TRN-17).
     *
     * @param stallWeeks weeks in a row, up to the latest, with no new best estimated one-rep max or
     *     volume (SPEC §5.6)
     * @param weightUnit the unit to show its records, chart and volumes in: its own, else the
     *     gym-weights default (FR-TRN-49). The figures themselves are in kg
     * @param ownWeightUnit its own unit; null when it follows the default
     * @param setsInKg its sets typed in kg, so choosing lb can ask about them; setsInLb the same
     */
    public record ExerciseReport(
            UUID exerciseId,
            String name,
            WeightRule weightRule,
            List<SetRecord> quantities,
            List<ExerciseSession> history,
            List<BestSet> bestSets,
            ExerciseRecords records,
            int stallWeeks,
            WeightUnit weightUnit,
            @Schema(nullable = true) WeightUnit ownWeightUnit,
            int setsInKg,
            int setsInLb) {}

    /**
     * One session's work on the exercise, oldest first.
     *
     * @param sets every set done, warm-ups included, so each can be opened and changed (FR-TRN-48)
     * @param topLoad the heaviest counted load
     * @param bestE1rm the best estimated one-rep max (Epley); null if every set was above
     *     {@code training.e1rmMaxReps}
     */
    public record ExerciseSession(
            UUID workoutId,
            LocalDate occurredOn,
            String sessionName,
            @Schema(nullable = true) Integer weekNo,
            List<HistorySet> sets,
            BigDecimal topLoad,
            @Schema(nullable = true) BigDecimal bestE1rm,
            BigDecimal volume) {}

    /**
     * A set done, as an exercise's history shows it (FR-TRN-47). The figures it doesn't record are
     * null (FR-TRN-40).
     *
     * @param rpe how hard it was, as RPE (FR-TRN-12); null when no effort was given
     * @param version the set's version (FR-SYNC-02): send it back as expectedVersion with a change
     */
    public record HistorySet(
            UUID id,
            UUID workoutExerciseId,
            int setNo,
            SetKind kind,
            @Schema(nullable = true) BigDecimal loadEntered,
            @Schema(nullable = true) BigDecimal loadCounted,
            @Schema(nullable = true) Integer reps,
            @Schema(nullable = true) Integer durationSeconds,
            @Schema(nullable = true) BigDecimal distanceMeters,
            @Schema(nullable = true) Integer count,
            @Schema(nullable = true) BigDecimal value,
            @Schema(nullable = true) BigDecimal rpe,
            @Schema(nullable = true) BigDecimal enteredAmount,
            WeightUnit enteredUnit,
            long version) {}

    /**
     * A set of weight and reps, with where it was done so it can be opened (FR-TRN-48).
     *
     * @param setId the set; null only for sets reported before ids were given
     */
    public record BestSet(
            LocalDate occurredOn,
            BigDecimal loadEntered,
            BigDecimal loadCounted,
            int reps,
            @Schema(nullable = true) BigDecimal e1rm,
            @Schema(nullable = true) UUID setId,
            @Schema(nullable = true) UUID workoutId,
            BigDecimal enteredAmount,
            WeightUnit enteredUnit) {}

    /**
     * The standing records. Any is null until the exercise has been done.
     *
     * @param heaviestSet the set that lifted {@code heaviestLoad}, the latest if several did
     * @param bestE1rmSet the set behind {@code bestE1rm}
     * @param bestVolumeWorkoutId the session with {@code bestVolume}
     */
    public record ExerciseRecords(
            @Schema(nullable = true) BigDecimal heaviestLoad,
            @Schema(nullable = true) BigDecimal bestE1rm,
            @Schema(nullable = true) BigDecimal bestVolume,
            List<RepsAtLoad> mostRepsAtLoad,
            @Schema(nullable = true) BestSet heaviestSet,
            @Schema(nullable = true) BestSet bestE1rmSet,
            @Schema(nullable = true) UUID bestVolumeWorkoutId,
            @Schema(nullable = true) LocalDate bestVolumeOn) {}

    public record RepsAtLoad(
            BigDecimal load,
            int reps,
            LocalDate occurredOn,
            @Schema(nullable = true) UUID setId,
            @Schema(nullable = true) UUID workoutId) {}

    /** Every exercise with a set done in a finished session, for the exercises list (FR-TRN-47). */
    public record ExerciseSummaries(List<ExerciseSummary> exercises) {}

    /**
     * What an exercise's history comes to, for the list and the merge comparison (FR-TRN-02).
     *
     * @param sessions finished sessions it was done in
     * @param sets sets done, warm-ups included
     * @param lastBest the best set of weight and reps the last time it was done; null for an exercise
     *     measured another way
     * @param heaviestLoad the heaviest counted load ever; null as for {@code lastBest}
     */
    public record ExerciseSummary(
            UUID exerciseId,
            int sessions,
            int sets,
            LocalDate firstDone,
            LocalDate lastDone,
            @Schema(nullable = true) BestSet lastBest,
            @Schema(nullable = true) BigDecimal heaviestLoad) {}

    /**
     * Weekly sets and volume by muscle or muscle group (FR-TRN-18). Primary muscles count fully,
     * secondary ones at {@code training.secondaryMuscleWeight}.
     *
     * @param weeks the weeks covered, each starting on your week start
     * @param bodyMap each muscle's share of the busiest muscle's weekly average volume, 0 to 1, for
     *     shading the body map
     */
    public record MuscleReport(
            String by,
            List<LocalDate> weeks,
            List<MuscleRow> rows,
            List<BodyMapShade> bodyMap,
            BigDecimal secondaryWeight) {}

    /**
     * @param key a muscle key, or a group key when by group
     * @param groupKey the group it belongs to (itself, by group)
     * @param sets weekly sets credited, one per week in order
     * @param volume weekly volume credited, one per week in order
     */
    public record MuscleRow(
            String key,
            String name,
            String groupKey,
            List<BigDecimal> sets,
            List<BigDecimal> volume,
            BigDecimal averageWeeklySets,
            BigDecimal averageWeeklyVolume) {}

    public record BodyMapShade(String muscleKey, double intensity) {}

    /**
     * Sessions and blocks (FR-TRN-19).
     *
     * @param stalls exercises that haven't improved for at least {@code stallWeeks} weeks, the
     *     longest first
     */
    public record SessionReport(
            UUID blockId,
            String blockName,
            List<SessionSeries> sessions,
            BigDecimal blockVolume,
            @Schema(nullable = true) UUID previousBlockId,
            @Schema(nullable = true) String previousBlockName,
            @Schema(nullable = true) BigDecimal previousBlockVolume,
            @Schema(nullable = true) Double blockPercentChange,
            int sessionsDone,
            int sessionsPlanned,
            int stallWeeks,
            List<Stall> stalls) {}

    /** One session template's volume in each week of the block. */
    public record SessionSeries(String name, List<SeriesWeek> weeks) {}

    /**
     * @param volume null for a week not done
     * @param percentChange against the previous same session; null when there's nothing to compare
     */
    public record SeriesWeek(
            int week,
            @Schema(nullable = true) BigDecimal volume,
            @Schema(nullable = true) Double percentChange) {}

    /**
     * An exercise that hasn't improved, with what it would take to move it on.
     *
     * @param weeks weeks in a row, up to the latest, with no new best
     * @param best the set with the best estimated one-rep max, ever
     * @param latest the latest session's best set
     * @param target a set that would beat {@code best}: more reps at the latest load, or failing
     *     that one more rep at the best's load. Null when neither stays within {@code
     *     training.e1rmMaxReps}
     */
    public record Stall(
            UUID exerciseId,
            String name,
            int weeks,
            @Schema(nullable = true) BestSet best,
            @Schema(nullable = true) BestSet latest,
            @Schema(nullable = true) StallTarget target) {}

    /**
     * A set to aim for: the load as you'd enter it (in kg, and as typed in its unit), and the reps.
     */
    public record StallTarget(BigDecimal loadEntered, int reps, BigDecimal enteredAmount, WeightUnit enteredUnit) {}
}
