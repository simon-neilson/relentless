package app.relentless.goals;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.metrics.MetricStatesApi;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Request and response shapes for {@code /api/v1/goals} and {@code /api/v1/today/layout} (SPEC §4.18). */
public final class GoalsApi {

    private GoalsApi() {}

    /** How a goal is going (FR-GOAL-04). */
    public enum GoalStatus {
        /** Reached for the period. */
        DONE,
        ON_TRACK,
        BEHIND,
        OFF_TRACK,
        /** The day or week is still open and the goal not reached yet: not judged. */
        TO_GO,
        /** Not enough time or data yet to judge. */
        TOO_EARLY,
        NO_DATA,
        /** On a session category or type that's archived: kept, and not judged (FR-GOAL-11). */
        PAUSED
    }

    /** A measured goal reads a figure the app already has; a habit is ticked off (FR-GOAL-01). */
    public enum GoalKind {
        MEASURED,
        HABIT
    }

    /**
     * One goal and how it's going on a day (FR-GOAL-04, FR-GOAL-05).
     *
     * @param sectionId the context section the goal is defined in, where it's edited (Your coach)
     * @param metric the stats metric the goal reads; null for a habit, or a goal the app can't
     *     measure yet
     * @param coveredBy the standard Today card that already shows this goal ({@code budget} or
     *     {@code macros}), so Today shows it there rather than twice; null for none
     * @param value the goal's figure for the period: the day's or week's total, the latest trend for
     *     a by-date goal, the 7-day mean for an ongoing one, the days ticked for a habit. Null with no
     *     data, which for a level such as weight means no reading in the period (the last 7 days for
     *     a by-date or ongoing goal).
     * @param severity how far off it is, 0 to 1, for the colour running from behind to off track
     * @param progress how full the goal's bar is, 0 to 1
     * @param periodFrom first day of the period the figure covers
     * @param periodTo last day of that period
     * @param expected where the goal should be by now: a weekly goal's pace, or a by-date goal's
     *     line from the start to the target
     * @param start the starting figure of a by-date goal, or of an ongoing one still on its way
     * @param startedOn the day it started from, when there's a starting figure
     * @param due a by-date goal's due date
     * @param neededPerWeek the change a week a by-date goal still needs, signed
     * @param recentChange an ongoing level goal outside its target, such as weight still above it:
     *     the last 7 days' mean less the mean of the 7 days ending 2 weeks before, signed. It's what
     *     the goal is judged on, as it has no date to pace against. Null otherwise, or with too few
     *     readings to tell.
     * @param ticked a habit was ticked on the day; null for a measured goal
     * @param streak a habit's run of ticked days up to the day; 0 for a measured goal
     * @param history the 7 periods before this one, oldest first (fewer before the goal started)
     * @param summary the goal in words, such as "Daily protein: at least 180 g a day"
     * @param milestones the goal's milestones and the next one (FR-GOAL-18); null for a goal
     *     without. With them, {@code status}, {@code severity} and {@code expected} are for the next
     *     milestone, judged on its stretch of the line (FR-GOAL-19); {@code progress} and {@code
     *     neededPerWeek} stay the whole goal's.
     * @param canBreakDown the goal is long enough to be broken into milestones and has none
     *     (FR-GOAL-18, FR-GOAL-21)
     * @param actions what's waiting on the person's answer for this goal, in the order to offer them
     *     (FR-GOAL-22): Keep, Raise or Retire once it's reached; Move the date, Keep it going or Retire
     *     once its date has passed; Re-plan once a milestone was passed by. Empty for none.
     * @param pausedOn the day the person paused it, while it's paused (FR-GOAL-22); its status is
     *     then {@code PAUSED}
     * @param source how its metric's source holds it (FR-MET-07): waiting for data (status {@code
     *     NO_DATA}, never judged), paused by itself (status {@code PAUSED}) or Late; null when its
     *     metric is coming in, it has none, or the person paused it
     * @param onDeficit judged on the day's calorie deficit while weigh-ins are too few to judge it
     *     (FR-GOAL-04, D75)
     */
    public record GoalProgress(
            UUID id,
            UUID sectionId,
            String name,
            GoalKind kind,
            @Schema(nullable = true) String metric,
            TargetComparator comparator,
            BigDecimal target,
            @Schema(nullable = true) BigDecimal targetHigh,
            String unit,
            TargetCadence cadence,
            boolean showOnToday,
            @Schema(nullable = true) String coveredBy,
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
            @Schema(nullable = true) Double recentChange,
            @Schema(nullable = true) Boolean ticked,
            int streak,
            List<GoalStatus> history,
            String summary,
            @Schema(nullable = true) GoalMilestones milestones,
            boolean canBreakDown,
            List<GoalAction> actions,
            @Schema(nullable = true) LocalDate judgedTo,
            List<GoalPart> parts,
            @Schema(nullable = true) LocalDate pausedOn,
            @Schema(nullable = true) GoalSource source,
            boolean onDeficit) {

        /** Without a source hold: its metric is coming in, or it has none. */
        public GoalProgress(
                UUID id,
                UUID sectionId,
                String name,
                GoalKind kind,
                String metric,
                TargetComparator comparator,
                BigDecimal target,
                BigDecimal targetHigh,
                String unit,
                TargetCadence cadence,
                boolean showOnToday,
                String coveredBy,
                Double value,
                GoalStatus status,
                double severity,
                double progress,
                LocalDate periodFrom,
                LocalDate periodTo,
                Double expected,
                Double start,
                LocalDate startedOn,
                LocalDate due,
                Double neededPerWeek,
                Double recentChange,
                Boolean ticked,
                int streak,
                List<GoalStatus> history,
                String summary,
                GoalMilestones milestones,
                boolean canBreakDown,
                List<GoalAction> actions,
                LocalDate judgedTo,
                List<GoalPart> parts,
                LocalDate pausedOn) {
            this(
                    id,
                    sectionId,
                    name,
                    kind,
                    metric,
                    comparator,
                    target,
                    targetHigh,
                    unit,
                    cadence,
                    showOnToday,
                    coveredBy,
                    value,
                    status,
                    severity,
                    progress,
                    periodFrom,
                    periodTo,
                    expected,
                    start,
                    startedOn,
                    due,
                    neededPerWeek,
                    recentChange,
                    ticked,
                    streak,
                    history,
                    summary,
                    milestones,
                    canBreakDown,
                    actions,
                    judgedTo,
                    parts,
                    pausedOn,
                    null,
                    false);
        }

        /** As judged, marked as judged on the day's deficit or not (FR-GOAL-04, D75). */
        public GoalProgress(
                UUID id,
                UUID sectionId,
                String name,
                GoalKind kind,
                String metric,
                TargetComparator comparator,
                BigDecimal target,
                BigDecimal targetHigh,
                String unit,
                TargetCadence cadence,
                boolean showOnToday,
                String coveredBy,
                Double value,
                GoalStatus status,
                double severity,
                double progress,
                LocalDate periodFrom,
                LocalDate periodTo,
                Double expected,
                Double start,
                LocalDate startedOn,
                LocalDate due,
                Double neededPerWeek,
                Double recentChange,
                Boolean ticked,
                int streak,
                List<GoalStatus> history,
                String summary,
                GoalMilestones milestones,
                boolean canBreakDown,
                List<GoalAction> actions,
                LocalDate judgedTo,
                List<GoalPart> parts,
                LocalDate pausedOn,
                boolean onDeficit) {
            this(
                    id,
                    sectionId,
                    name,
                    kind,
                    metric,
                    comparator,
                    target,
                    targetHigh,
                    unit,
                    cadence,
                    showOnToday,
                    coveredBy,
                    value,
                    status,
                    severity,
                    progress,
                    periodFrom,
                    periodTo,
                    expected,
                    start,
                    startedOn,
                    due,
                    neededPerWeek,
                    recentChange,
                    ticked,
                    streak,
                    history,
                    summary,
                    milestones,
                    canBreakDown,
                    actions,
                    judgedTo,
                    parts,
                    pausedOn,
                    null,
                    onDeficit);
        }

        /**
         * Where a by-date goal's pace line is on the day, as a share of the way from its start to its
         * target, 0 to 1: the mark on its bar. Null for any other goal, or one without a start.
         */
        @JsonProperty
        @Schema(nullable = true)
        public @Nullable Double paceShare() {
            if (cadence != TargetCadence.BY_DATE
                    || start == null
                    || expected == null
                    || target == null
                    || target.doubleValue() == start) {
                return null;
            }
            double share = (expected - start) / (target.doubleValue() - start);
            return Math.min(1, Math.max(0, share));
        }

        /**
         * Whether the goal's row shows its figure against its target, "3 / 5": a measured goal counted
         * by the day, week or month, with a figure and not paused.
         */
        @JsonProperty
        public boolean showsCount() {
            return kind != GoalKind.HABIT
                    && value != null
                    && target != null
                    && status != GoalStatus.PAUSED
                    && (cadence == TargetCadence.DAILY
                            || cadence == TargetCadence.WEEKLY
                            || cadence == TargetCadence.MONTHLY);
        }

        /** This goal held by its metric's source (FR-MET-07): its status, and why. */
        public GoalProgress held(GoalStatus held, List<GoalAction> heldActions, GoalSource why) {
            return new GoalProgress(
                    id,
                    sectionId,
                    name,
                    kind,
                    metric,
                    comparator,
                    target,
                    targetHigh,
                    unit,
                    cadence,
                    showOnToday,
                    coveredBy,
                    value,
                    held,
                    held == status ? severity : 0,
                    progress,
                    periodFrom,
                    periodTo,
                    expected,
                    start,
                    startedOn,
                    due,
                    neededPerWeek,
                    recentChange,
                    ticked,
                    streak,
                    history,
                    summary,
                    milestones,
                    canBreakDown,
                    heldActions,
                    judgedTo,
                    parts,
                    pausedOn,
                    why,
                    onDeficit && held == status);
        }
    }

    /**
     * How a goal's metric's source holds it (FR-MET-07): it has never had a source, so it waits for
     * data and is never judged; it lost its source, so it's paused by itself until data comes back; or
     * it's Late, judged as usual and marked with the (!).
     */
    public enum GoalSourceHold {
        WAITING_FOR_DATA,
        PAUSED,
        LATE
    }

    /**
     * A goal held by its metric's source (FR-MET-07), with the metric's state for the words and the
     * fix (§4.28).
     *
     * @param since the day it was paused from: the day its metric went Late, or the day after its
     *     last data; null unless {@code hold} is {@code PAUSED}
     */
    public record GoalSource(
            GoalSourceHold hold,
            MetricStatesApi.MetricStateView metric,
            @Schema(nullable = true) LocalDate since) {}

    /**
     * One part of a goal made of several, such as a budget's limit for a category (FR-MON-11),
     * judged on its own by the goal's rule.
     */
    public record GoalPart(
            String name,
            String metric,
            double target,
            @Schema(nullable = true) Double value,
            GoalStatus status,
            double progress,
            @Schema(nullable = true) Double expected) {}

    /** What can be done with a goal at a turn in its life (FR-GOAL-22). */
    public enum GoalAction {
        /** Reached: hold it, as an ongoing goal at the target, with no milestones. */
        KEEP,
        /** Reached: a new target, and a date for it. */
        RAISE,
        /** No longer wanted: it leaves Today, and its history stays. */
        RETIRE,
        /** Its date passed: a new date, with a new plan. */
        MOVE_DATE,
        /** Its date passed: carry on without one, as an ongoing goal. */
        KEEP_GOING,
        /** A milestone was passed by: what's left, from today's figure, over the remaining dates. */
        REPLAN,
        /** Retired: make it active again. */
        REACTIVATE,
        /** Active: stop judging it for now, with its dates held. */
        PAUSE,
        /** Paused: judge it again, moving its date and open milestones back by the time paused if asked. */
        RESUME
    }

    /**
     * Answers a goal at a turn in its life (FR-GOAL-22). Nothing changes without this.
     *
     * @param target the new target, for {@code RAISE}
     * @param due the new date, for {@code RAISE} (optional) and {@code MOVE_DATE}
     * @param shift for {@code RESUME}: move the goal's date and its open milestones back by the
     *     days it was paused
     */
    public record GoalLifecycleRequest(
            @NotNull GoalAction action,
            @Schema(nullable = true) BigDecimal target,
            @Schema(nullable = true) LocalDate due,
            @Schema(nullable = true) Boolean shift) {}

    /** How a milestone stands (FR-GOAL-19). */
    public enum MilestoneState {
        /** The figure got there, on a day with a real reading. */
        REACHED,
        /** Its date passed before it was reached. Shown muted, never as a fault. */
        PASSED,
        /** The one the goal is judged by now. */
        NEXT,
        /** Still to come after the next. */
        AHEAD
    }

    /**
     * One milestone, or the goal itself as the last.
     *
     * @param number its place, from 1
     * @param reachedOn the day it was reached; null if not yet
     * @param daysEarly days before its date it was reached; negative when late, null if not reached
     * @param last true for the goal's own target
     */
    public record GoalMilestone(
            int number,
            double value,
            LocalDate due,
            MilestoneState state,
            @Schema(nullable = true) LocalDate reachedOn,
            @Schema(nullable = true) Integer daysEarly,
            boolean last) {}

    /**
     * A goal's milestones on a day (FR-GOAL-18 to FR-GOAL-20).
     *
     * @param count how many, counting the goal itself as the last
     * @param reached how many are reached
     * @param next the number of the next one; null once the goal is reached
     * @param nextProgress how much of the way from the point before to the next one is covered, 0
     *     to 1
     * @param nextNeededPerWeek the change a week the next one still needs, signed
     * @param toGo how far the figure is from the next one, always positive
     * @param plannedFrom the figure the current plan started from
     * @param plannedOn the day it started
     * @param items every milestone in date order, the goal last
     */
    public record GoalMilestones(
            int count,
            int reached,
            @Schema(nullable = true) Integer next,
            double nextProgress,
            @Schema(nullable = true) Double nextNeededPerWeek,
            @Schema(nullable = true) Double toGo,
            double plannedFrom,
            LocalDate plannedOn,
            List<GoalMilestone> items) {}

    /** A milestone to save: a figure to be at by a date. */
    public record MilestoneInput(
            @NotNull BigDecimal value, @NotNull LocalDate due) {}

    /**
     * Asks for a plan of milestones (FR-GOAL-18). Give a goal's id, or a draft goal's measure.
     *
     * @param goalId a saved goal; the rest describe a draft when it's null
     * @param metric a draft's metric key, such as {@code weight_kg}
     * @param due the goal's date; needed for an ongoing goal, which takes it from a pace
     * @param everyWeeks weeks between milestones: 2, 4 or 6; null for the setting
     */
    public record MilestonePlanRequest(
            @Schema(nullable = true) UUID goalId,

            @Schema(nullable = true) @Pattern(regexp = "^[a-z][a-z0-9_.]{0,59}$")
            String metric,

            @Schema(nullable = true) TargetComparator comparator,
            @Schema(nullable = true) BigDecimal target,
            @Schema(nullable = true) LocalDate due,
            @Schema(nullable = true) Integer everyWeeks) {}

    /**
     * A pace an ongoing goal could be broken down at (FR-GOAL-18).
     *
     * @param perWeek the change a week, signed
     * @param own whether it's the person's own rate over the last 8 weeks
     */
    public record MilestonePace(double perWeek, LocalDate due, boolean own) {}

    /**
     * A plan of milestones, not saved (FR-GOAL-18).
     *
     * @param start today's figure, which the plan starts from; null without a recent reading
     * @param due the goal's date the plan runs to; null for an ongoing goal not given one
     * @param milestones the milestones in date order, the last being the goal itself; empty when it
     *     can't be planned yet
     * @param paces for an ongoing goal: dates it could be reached by, to pick from
     * @param problem why it can't be planned, in words; null when it can
     */
    public record MilestonePlan(
            @Schema(nullable = true) Double start,
            LocalDate startedOn,
            @Schema(nullable = true) LocalDate due,
            int everyWeeks,
            String unit,
            List<MilestoneInput> milestones,
            List<MilestonePace> paces,
            @Schema(nullable = true) String problem) {}

    /**
     * A goal's milestones to save, replacing those it has (FR-GOAL-18, FR-GOAL-23). Leave out the
     * goal's own target: it's always the last.
     *
     * @param due the goal's date; for an ongoing goal, the date it's now by, which makes it a goal by
     *     a date. Null keeps the goal's date.
     */
    public record SaveMilestonesRequest(
            @NotNull @Size(max = 11) List<@Valid @NotNull MilestoneInput> milestones,
            @Schema(nullable = true) LocalDate due) {}

    /**
     * @param goals in the user's priority order
     * @param line Today's line: how the day stands, in a sentence or two (FR-GOAL-13)
     */
    public record GoalsResponse(LocalDate date, List<GoalProgress> goals, TodayLine line) {}

    /** Which way a figure moving with a goal is going for it (FR-GOAL-17). */
    public enum MovingVerdict {
        /** Moved the way that helps the goal by more than its usual week-to-week spread. */
        HELPING,
        /** Within its usual spread. */
        USUAL,
        /** Moved the other way by more than its usual spread. */
        WATCH
    }

    /**
     * A figure that tends to move a goal of its kind, against the person's own usual (FR-GOAL-17).
     * It moves with the goal; it isn't proof of what caused it.
     *
     * @param helpsUp the figure helps the goal by going up; false, by going down
     * @param recent its average a day over the last 4 weeks
     * @param usual its average a day over the 8 weeks before
     * @param size how far it moved against its usual spread, the helpful way positive, from -1 to 1
     * @param ownGoal it has a goal of its own, whose status set the verdict
     */
    public record MovingFigure(
            String metric,
            String label,
            String unit,
            boolean helpsUp,
            double recent,
            double usual,
            MovingVerdict verdict,
            double size,
            boolean ownGoal) {}

    /**
     * A goal's page (FR-GOAL-16): how it stands on the day, and what's moving with it. Its chart
     * comes from {@code GET /trends} on the goal's metric, or {@link GoalChartWeeks} for a weekly goal.
     */
    public record GoalPage(LocalDate date, GoalProgress goal, List<MovingFigure> moving) {}

    /**
     * A weekly goal's chart (FR-GOAL-16): its figure for each week the window touches, oldest first,
     * worked out by the goal's own rule. Empty for a goal that isn't weekly or can't be measured.
     */
    public record GoalChartWeeks(List<GoalChartWeek> weeks) {}

    /**
     * One week on a weekly goal's chart.
     *
     * @param start the week's first day, on the person's week-start day
     * @param value the week's figure as the goal judges it; null when nothing could be judged
     * @param underWay the week holds today, so its figure is so far
     */
    public record GoalChartWeek(
            LocalDate start, @Schema(nullable = true) Double value, boolean underWay) {}

    /**
     * A retired goal, under Past goals at the end of the Goals tab (FR-GOAL-22).
     *
     * @param goal the goal as it stood on the day it was retired
     * @param retiredOn the day it was retired
     * @param reachedOn the day it was reached, if it was
     */
    public record PastGoal(
            GoalProgress goal,
            LocalDate retiredOn,
            @Schema(nullable = true) LocalDate reachedOn) {}

    /** @param goals the most recently retired first */
    public record PastGoalsResponse(List<PastGoal> goals) {}

    /** What a To check item is about (FR-TRD-16). */
    public enum CheckKind {
        /** A goal was reached: Keep, Raise or Retire. */
        GOAL_REACHED,
        /** A goal's date passed before it was reached: Move the date, Keep it going or Retire. */
        GOAL_DATE_PASSED,
        /** A milestone's date passed before it was reached: Re-plan, Keep the plan or Move the date. */
        MILESTONE_PASSED,
        /** A back-fill or import draft waiting for review. */
        DRAFT,
        /** A question the coach asked in Log that hasn't been answered. */
        COACH_QUESTION,
        /** A goal suggested from a section, or a change to one, waiting for Confirm or Not now (D78). */
        GOAL_TO_CONFIRM
    }

    /**
     * One thing on To check: something already recorded or already asked, waiting on the person's
     * answer (FR-TRD-16). Nothing on it is made up.
     *
     * @param key stays the same for the same item from day to day
     * @param since the day it started waiting
     * @param goal the goal it's about, for a goal or milestone item
     * @param actions the answers to offer for a goal or milestone item, in order
     * @param draftId the draft to review, for a draft
     * @param title the draft's title, for a draft
     * @param day the Log day the coach asked on, for a coach question
     * @param target the suggested goal, for a goal to confirm; confirm or reject it by its id and
     *     version (PATCH /context/targets/{id})
     * @param replaces the goal it would change, for a change to one; null for a new goal
     */
    public record TodayCheck(
            String key,
            CheckKind kind,
            LocalDate since,
            @Schema(nullable = true) GoalProgress goal,
            List<GoalAction> actions,
            @Schema(nullable = true) UUID draftId,
            @Schema(nullable = true) String title,
            @Schema(nullable = true) LocalDate day,
            @Schema(nullable = true) app.relentless.context.targets.TargetsApi.Target target,
            @Schema(nullable = true) app.relentless.context.targets.TargetsApi.Target replaces) {}

    /**
     * To check on a day (FR-TRD-16).
     *
     * @param items newest first, each waiting fewer than {@code today.checkDays} days; the card shows
     *     the first three and See all for the rest
     */
    public record TodayChecks(LocalDate date, List<TodayCheck> items) {}

    /** What Today's line says (FR-GOAL-13). */
    public enum TodayLineKind {
        /** No goals on Today: it offers to set them. */
        NO_GOALS,
        /** Goals need attention, named in {@code items}, worst first. */
        ATTENTION,
        /** Every goal judged is on track or done; {@code missing} may name one not judged yet. */
        ON_TRACK,
        /** Nothing can be judged yet; {@code missing} says what's missing. */
        WAITING
    }

    /** What would put a goal right today, in the line's words (FR-GOAL-13). */
    public enum TodayLineFix {
        /** {@code amount} still to go today. */
        SHORT_TODAY,
        /** {@code amount} short of the day's target, and the day's figure is final (FR-GOAL-04). */
        SHORT_FINAL,
        /** {@code amount} over today's limit. */
        OVER_TODAY,
        /** {@code amount} still to go this week. */
        SHORT_THIS_WEEK,
        /** {@code amount} over the week's limit. */
        OVER_THIS_WEEK,
        /** {@code amount} still to go this money month (FR-MON-10). */
        SHORT_THIS_MONTH,
        /** {@code amount} over the money month's limit, or its pace. */
        OVER_THIS_MONTH,
        /** A week's average {@code amount} a day under the target. */
        UNDER_A_DAY_THIS_WEEK,
        /** A week's average {@code amount} a day over the target. */
        OVER_A_DAY_THIS_WEEK,
        /** {@code amount} above the line to the target by {@code due}. */
        ABOVE_LINE,
        /** {@code amount} below the line to the target by {@code due}. */
        BELOW_LINE,
        /** {@code amount} above the target, with no date. */
        ABOVE_TARGET,
        /** {@code amount} below the target, with no date. */
        BELOW_TARGET,
        /** A habit not ticked yet today. */
        TICK_TODAY,
        /** No figure to put it right with: the status says how it stands. */
        STATUS,
        /** No data for it yet. */
        NO_DATA,
        /** Too soon to tell how it's going. */
        TOO_EARLY
    }

    /**
     * One goal named in Today's line.
     *
     * @param amount the figure in the goal's unit, always positive; null where the fix has none
     * @param due a by-date goal's due date, for the line to it
     */
    public record TodayLineItem(
            UUID goalId,
            String name,
            GoalStatus status,
            TodayLineFix fix,
            @Schema(nullable = true) Double amount,
            String unit,
            @Schema(nullable = true) LocalDate due) {}

    /**
     * Today's line (FR-GOAL-13), worked out by code from goal progress, with no AI. The apps word
     * it from their strings files.
     *
     * @param total the goals on Today
     * @param onTrack those on track or done
     * @param items the goals that need attention, worst first, at most two
     * @param missing one goal not judged yet, and why; null for none
     */
    public record TodayLine(
            TodayLineKind kind,
            int total,
            int onTrack,
            List<TodayLineItem> items,
            @Schema(nullable = true) TodayLineItem missing) {}

    /** One goal's place in the order, and whether it shows on Today. */
    public record GoalPlace(@NotNull UUID id, boolean showOnToday) {}

    /** The goals in their new order, first first. Goals left out go after them. */
    public record PlaceGoalsRequest(
            @NotNull @Size(max = 100) List<@Valid @NotNull GoalPlace> goals) {}

    /**
     * One of Today's standard cards (FR-GOAL-06).
     *
     * @param key {@code budget}, {@code coach}, {@code energy}, {@code macros}, {@code metrics},
     *     {@code recap} (Your week, FR-COACH-11), {@code session} or {@code timeline} ({@code vitals} was folded into {@code metrics});
     *     cards added later get their own keys
     */
    public record TodayCard(
            @NotBlank @Pattern(regexp = "^[a-z][a-zA-Z0-9]{0,30}$")
            String key,

            boolean shown,

            @Schema(
                    nullable = true,
                    description = "True when the person hasn't set this card themselves, so it shows by its rule:"
                            + " Today's food cards show while food is part of how they use the app (FR-TRD-12)."
                            + " Saving with false or no value makes shown the person's own choice.")
            Boolean auto) {

        public TodayCard(String key, boolean shown) {
            this(key, shown, null);
        }

        boolean isAuto() {
            return Boolean.TRUE.equals(auto);
        }
    }

    /**
     * Today's standard cards in order, each shown or hidden, and the Metrics card's tiles.
     *
     * @param metrics the Metrics card's tiles in order, as stats metric names (FR-TRD-09). Always
     *     filled in a response, with the defaults when none are saved. Left out of a save, the saved
     *     tiles stay as they are.
     * @param foodInUse whether Today's food cards show by their rule (FR-TRD-12); response only
     */
    public record TodayLayout(
            @NotNull @Size(max = 30) List<@Valid @NotNull TodayCard> cards,

            @Schema(nullable = true) @Size(max = TodayLayouts.MAX_METRICS)
            List<@NotNull @Pattern(regexp = "^[a-z][a-zA-Z0-9_.]{0,79}$") String> metrics,

            @Schema(
                    nullable = true,
                    description = "Whether food is part of how the person uses the app: food logged in the last"
                            + " today.foodRecentDays days, or an active goal on energy, a deficit or a macro"
                            + " (FR-TRD-12). Filled in a response; ignored in a save.")
            Boolean foodInUse) {

        public TodayLayout(List<TodayCard> cards, List<String> metrics) {
            this(cards, metrics, null);
        }
    }
}
