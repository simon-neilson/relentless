package app.relentless.sharing;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.goals.GoalsApi.GoalStatus;
import app.relentless.goals.GoalsApi.MilestoneState;
import app.relentless.sessions.SessionCatalog.SetRecord;
import app.relentless.training.RecordKind;
import app.relentless.training.ReportApi.CellStatus;
import app.relentless.training.SetKind;
import app.relentless.training.WeightRule;
import app.relentless.user.WeightUnit;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * What a manager reads of one person who shares with them (SPEC FR-SHR-05, FR-SHR-06), read-only.
 * Every type is built for the manager, so nothing the person keeps to themselves can slip in with
 * a type shared with the person's own screens: no calories, heart rate, notes, effort ratings,
 * bodyweight or a goal's why. Where body measurements aren't shared, an exercise that counts
 * bodyweight shows its reps and the load as entered, and its volume is left out of every figure,
 * which say so with {@code bodyweightLeftOut}.
 *
 * <p>Every weight is in kg. Where the person logs pounds (FR-TRN-49), {@code weightUnit} says which unit
 * to show figures in, and each set carries the weight as typed ({@code enteredAmount} in {@code
 * enteredUnit}), to show as it is rather than converted.
 */
public final class PersonApi {

    private PersonApi() {}

    /**
     * Who the page is about: their name, what they share and since when.
     *
     * @param shares their own category names, and "Body measurements" when shared
     * @param body body measurements are shared
     */
    public record PersonHeader(UUID shareId, String name, Instant since, List<String> shares, boolean body) {}

    /**
     * A person's Overview (FR-SHR-06).
     *
     * @param weekStart the first day of the person's week, in their calendar
     * @param today today, in the person's calendar
     * @param thisWeek this week's sessions, newest first
     * @param weeks sessions in each of the last 8 weeks, this one last
     * @param weeklyTarget the target of a shared goal counting sessions each week, if they have one
     * @param records the latest personal records, newest first
     * @param block the active block's place; null without one of shared sessions
     * @param weightUnit the person's gym-weights unit, for the figures here
     */
    public record PersonOverview(
            PersonHeader person,
            List<PersonGoal> goals,
            LocalDate weekStart,
            LocalDate today,
            List<PersonSessionItem> thisWeek,
            List<PersonWeekCount> weeks,
            @Schema(nullable = true) Integer weeklyTarget,
            List<PersonRecord> records,
            @Schema(nullable = true) PersonBlock block,
            WeightUnit weightUnit) {}

    /** Sessions in one of the person's weeks. */
    public record PersonWeekCount(LocalDate weekStart, int sessions) {}

    /**
     * A shared goal and how it's going (FR-SHR-05, FR-GOAL-04): never its why.
     *
     * @param value the goal's figure for the period; null with no data
     * @param severity how far off it is, 0 to 1
     * @param progress how full its bar is, 0 to 1
     * @param expected where it should be by now
     * @param history the 7 periods before this one, oldest first
     */
    public record PersonGoal(
            UUID id,
            String name,
            String metric,
            TargetComparator comparator,
            BigDecimal target,
            @Schema(nullable = true) BigDecimal targetHigh,
            String unit,
            TargetCadence cadence,
            @Schema(nullable = true) Double value,
            GoalStatus status,
            double severity,
            double progress,
            LocalDate periodFrom,
            LocalDate periodTo,
            @Schema(nullable = true) Double expected,
            @Schema(nullable = true) Double start,
            @Schema(nullable = true) LocalDate startedOn,
            @Schema(nullable = true) LocalDate due,
            @Schema(nullable = true) Double neededPerWeek,
            List<GoalStatus> history,
            @Schema(nullable = true) PersonMilestones milestones) {}

    /** A shared goal's milestones (FR-GOAL-18). */
    public record PersonMilestones(
            int count,
            int reached,
            @Schema(nullable = true) Integer next,
            double nextProgress,
            @Schema(nullable = true) Double toGo,
            List<PersonMilestone> items) {}

    public record PersonMilestone(
            int number,
            double value,
            LocalDate due,
            MilestoneState state,
            @Schema(nullable = true) LocalDate reachedOn,
            boolean last) {}

    /**
     * The active block's place: "week 3 of 6", sessions done against the plan.
     *
     * @param week the week of the next session still to do; the last week once every one is done
     */
    public record PersonBlock(UUID blockId, String name, int week, int weeks, int sessionsDone, int sessionsPlanned) {}

    /**
     * A personal record (§5.6).
     *
     * @param exerciseId null for a session's volume
     * @param value the load, estimated one-rep max or volume in kg; for most reps, the reps
     * @param atLoad for most reps at a load: that load
     * @param weightUnit the unit to show it in: its exercise's, else the person's gym default
     */
    public record PersonRecord(
            RecordKind kind,
            @Schema(nullable = true) UUID exerciseId,
            @Schema(nullable = true) String exerciseName,
            BigDecimal value,
            @Schema(nullable = true) BigDecimal atLoad,
            @Schema(nullable = true) BigDecimal previousValue,
            Instant achievedAt,
            UUID sessionId,
            WeightUnit weightUnit) {}

    /**
     * A finished session in a list (FR-TRN-25).
     *
     * @param type its session type's name
     * @param weekNo its block week; null outside a block
     * @param previousVolume the previous same session's; null if none, or when bodyweight was left out
     */
    public record PersonSessionItem(
            UUID id,
            LocalDate day,
            String name,
            @Schema(nullable = true) String type,
            @Schema(nullable = true) Instant startedAt,
            @Schema(nullable = true) Instant endedAt,
            @Schema(nullable = true) Integer weekNo,
            @Schema(nullable = true) BigDecimal volume,
            @Schema(nullable = true) BigDecimal previousVolume,
            boolean bodyweightLeftOut) {}

    /**
     * Finished sessions from {@code from} to {@code to}, newest first.
     *
     * @param weightUnit the person's gym-weights unit, for the volumes
     */
    public record PersonSessions(
            LocalDate from, LocalDate to, List<PersonSessionItem> sessions, WeightUnit weightUnit) {}

    /**
     * A finished session's summary with every set (FR-TRN-13), read-only.
     *
     * @param percentChange volume against the previous same session; null if none
     * @param headline its type's headline total, where it has one
     * @param weightUnit the person's gym-weights unit, for the session's volume
     */
    public record PersonSession(
            PersonSessionItem session,
            @Schema(nullable = true) Double percentChange,
            @Schema(nullable = true) PersonHeadline headline,
            List<PersonSessionExercise> exercises,
            List<PersonRecord> records,
            WeightUnit weightUnit) {}

    /** A session type's headline total (FR-TRN-40). */
    public record PersonHeadline(
            String name,
            String unit,
            BigDecimal value,
            @Schema(nullable = true) BigDecimal previousValue) {}

    /**
     * One exercise in a session, with its sets as done.
     *
     * @param measures what each set records (FR-TRN-40)
     * @param unit the unit of a number it records, such as a score; null if none
     * @param volume null when bodyweight was left out
     * @param weightUnit the unit its weights are in: its own, else the person's gym default
     */
    public record PersonSessionExercise(
            UUID exerciseId,
            String name,
            WeightRule weightRule,
            List<SetRecord> measures,
            @Schema(nullable = true) String unit,
            @Schema(nullable = true) BigDecimal volume,
            @Schema(nullable = true) BigDecimal previousVolume,
            boolean bodyweightLeftOut,
            List<PersonSet> sets,
            WeightUnit weightUnit) {}

    /**
     * A set as done. What its exercise doesn't record is null (FR-TRN-40).
     *
     * @param loadCounted null when it counts bodyweight and body measurements aren't shared
     * @param enteredAmount the weight as typed, in {@code enteredUnit}: show this, never a conversion
     */
    public record PersonSet(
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
            @Schema(nullable = true) WeightUnit enteredUnit) {}

    /** Every exercise done in a shared session (FR-TRN-47). */
    public record PersonExercises(List<PersonExerciseItem> exercises) {}

    /**
     * What an exercise's history in shared sessions comes to.
     *
     * @param lastBest the best set of weight and reps the last time; null for one measured another way
     * @param heaviestLoad null as for {@code lastBest}, or when bodyweight was left out
     * @param weightUnit the unit its weights are in: its own, else the person's gym default
     */
    public record PersonExerciseItem(
            UUID exerciseId,
            String name,
            int sessions,
            int sets,
            LocalDate firstDone,
            LocalDate lastDone,
            @Schema(nullable = true) PersonBestSet lastBest,
            @Schema(nullable = true) BigDecimal heaviestLoad,
            boolean bodyweightLeftOut,
            WeightUnit weightUnit) {}

    /**
     * A set of weight and reps, and the session it was in.
     *
     * @param loadCounted null, with {@code e1rm}, when bodyweight was left out
     * @param enteredAmount the weight as typed, in {@code enteredUnit}
     */
    public record PersonBestSet(
            LocalDate day,
            BigDecimal loadEntered,
            @Schema(nullable = true) BigDecimal loadCounted,
            int reps,
            @Schema(nullable = true) BigDecimal e1rm,
            @Schema(nullable = true) UUID sessionId,
            BigDecimal enteredAmount,
            WeightUnit enteredUnit) {}

    /**
     * An exercise's page (FR-TRN-47), from shared sessions alone: records, chart and history.
     *
     * @param history each session's work on it, oldest first
     * @param records null when bodyweight was left out
     * @param stallWeeks weeks in a row with no new best (§5.6)
     * @param weightUnit the unit its weights are in: its own, else the person's gym default
     */
    public record PersonExercise(
            UUID exerciseId,
            String name,
            WeightRule weightRule,
            List<SetRecord> measures,
            List<PersonExerciseSession> history,
            List<PersonBestSet> bestSets,
            @Schema(nullable = true) PersonExerciseRecords records,
            int stallWeeks,
            boolean bodyweightLeftOut,
            WeightUnit weightUnit) {}

    /** One session's work on an exercise. Figures are null when bodyweight was left out. */
    public record PersonExerciseSession(
            UUID sessionId,
            LocalDate day,
            String sessionName,
            @Schema(nullable = true) Integer weekNo,
            List<PersonSet> sets,
            @Schema(nullable = true) BigDecimal topLoad,
            @Schema(nullable = true) BigDecimal bestE1rm,
            @Schema(nullable = true) BigDecimal volume) {}

    /** An exercise's standing records. Any is null until it's been done. */
    public record PersonExerciseRecords(
            @Schema(nullable = true) BigDecimal heaviestLoad,
            @Schema(nullable = true) BigDecimal bestE1rm,
            @Schema(nullable = true) BigDecimal bestVolume,
            List<PersonRepsAtLoad> mostRepsAtLoad,
            @Schema(nullable = true) PersonBestSet heaviestSet,
            @Schema(nullable = true) PersonBestSet bestE1rmSet,
            @Schema(nullable = true) UUID bestVolumeSessionId,
            @Schema(nullable = true) LocalDate bestVolumeOn) {}

    public record PersonRepsAtLoad(
            BigDecimal load,
            int reps,
            LocalDate day,
            @Schema(nullable = true) UUID sessionId) {}

    /**
     * The active block's grid (FR-TRN-16), with its shared sessions alone.
     *
     * @param blockVolume the shared sessions' volume over the block
     * @param weightUnit the person's gym-weights unit, for the volumes
     */
    public record PersonPlan(
            UUID blockId,
            String name,
            int weeks,
            List<PersonPlanSession> sessions,
            List<PersonPlanWeek> weekTotals,
            BigDecimal blockVolume,
            int sessionsDone,
            int sessionsPlanned,
            boolean bodyweightLeftOut,
            WeightUnit weightUnit) {}

    public record PersonPlanSession(
            UUID sessionTemplateId, String name, List<PersonPlanCell> cells, List<PersonPlanExercise> exercises) {}

    /** One session in one week. */
    public record PersonPlanCell(
            int week,
            CellStatus status,
            @Schema(nullable = true) UUID sessionId,
            @Schema(nullable = true) LocalDate day,
            @Schema(nullable = true) BigDecimal volume,
            @Schema(nullable = true) BigDecimal previousVolume,
            @Schema(nullable = true) Double percentChange) {}

    public record PersonPlanExercise(
            UUID exerciseId, String name, boolean bodyweightLeftOut, List<PersonPlanExerciseCell> cells) {}

    /** One exercise in one week: its sets (weight × reps), and volume unless bodyweight was left out. */
    public record PersonPlanExerciseCell(
            int week,
            List<PersonPlanSet> sets,
            @Schema(nullable = true) BigDecimal volume,
            @Schema(nullable = true) BigDecimal previousVolume,
            @Schema(nullable = true) Double percentChange) {}

    /** A set in the grid: loadEntered in kg, and the weight as typed in its unit (FR-TRN-49). */
    public record PersonPlanSet(
            BigDecimal loadEntered, int reps, SetKind kind, BigDecimal enteredAmount, WeightUnit enteredUnit) {}

    public record PersonPlanWeek(
            int week,
            BigDecimal volume,
            @Schema(nullable = true) BigDecimal previousVolume,
            @Schema(nullable = true) Double percentChange,
            int sessionsDone,
            int sessionsPlanned) {}

    /**
     * Body measurements, when shared (FR-SHR-05): the weight trend and tape measurements.
     *
     * @param weight null with no weigh-ins in the window
     */
    public record PersonBody(
            int days, @Schema(nullable = true) PersonTrend weight, List<PersonTrend> measurements) {}

    /**
     * A measurement over the window.
     *
     * @param latest the trend at the window's end
     * @param change the trend's change over the window
     */
    public record PersonTrend(
            String key,
            String label,
            @Schema(nullable = true) String unit,
            @Schema(nullable = true) Double latest,
            @Schema(nullable = true) Double change,
            List<PersonPoint> series) {}

    /** A day's reading, if any, and the trend. */
    public record PersonPoint(
            LocalDate date,
            @Schema(nullable = true) Double value,
            @Schema(nullable = true) Double trend) {}
}
