package app.relentless.goals;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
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
            String summary) {}

    /**
     * @param goals in the user's priority order
     * @param line Today's line: how the day stands, in a sentence or two (FR-GOAL-13)
     */
    public record GoalsResponse(LocalDate date, List<GoalProgress> goals, TodayLine line) {}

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
        /** {@code amount} over today's limit. */
        OVER_TODAY,
        /** {@code amount} still to go this week. */
        SHORT_THIS_WEEK,
        /** {@code amount} over the week's limit. */
        OVER_THIS_WEEK,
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
     *     {@code session} or {@code timeline} ({@code vitals} was folded into {@code metrics});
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
