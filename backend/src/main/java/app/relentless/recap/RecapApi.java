package app.relentless.recap;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.goals.GoalsApi.GoalKind;
import app.relentless.goals.GoalsApi.GoalStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Response shapes for {@code /api/v1/recap} (FR-COACH-11): a week told as a short story, worked out
 * by code from what happened, with no AI. The apps word it from their strings files.
 */
public final class RecapApi {

    private RecapApi() {}

    /**
     * A week's story (FR-COACH-11). Cards with nothing to show are left out by the apps: an empty
     * list, or a null section.
     *
     * @param ended the week's last day has ended (D24), so its story is final
     * @param hasStory the week has data on at least {@code recap.minDays} of its days, or a goal
     *     judged; without it there's no story and Today shows no card
     * @param onToday Today offers this story now: it has one, and today is within the first {@code
     *     recap.todayDays} days after the week
     * @param goalsTotal the goals judged for the week
     * @param goalsOnTrack those done or on track
     * @param goals a card each, in priority order, at most {@code recap.maxGoalCards}
     * @param moreGoals goals left out of {@code goals}, counted on the first card
     * @param daysWithData the week's days with anything recorded, for a story without goals
     * @param food null unless food is part of how the person uses the app (FR-TRD-12) and some was
     *     logged this week
     * @param previousStart the week before's start, while it has a story; null otherwise
     * @param nextStart the week after's start, once it has ended; null otherwise
     * @param cardSeconds how long each card shows before the story moves on ({@code
     *     recap.cardSeconds}), unless motion is reduced
     */
    public record WeekRecap(
            LocalDate weekStart,
            LocalDate weekEnd,
            boolean ended,
            boolean hasStory,
            boolean onToday,
            int goalsTotal,
            int goalsOnTrack,
            List<RecapGoal> goals,
            int moreGoals,
            int daysWithData,
            List<RecapMoment> moments,
            @Schema(nullable = true) RecapSessions sessions,
            List<RecapFigure> figures,
            @Schema(nullable = true) RecapFood food,
            RecapNext next,
            @Schema(nullable = true) LocalDate previousStart,
            @Schema(nullable = true) LocalDate nextStart,
            int cardSeconds) {}

    /** What a goal's card leads with, by its kind (FR-COACH-11). */
    public enum RecapGoalFigure {
        /** A goal for each day: {@code daysMet} of {@code daysJudged}. */
        DAYS_MET,
        /** A habit for each day: {@code daysMet} days ticked of {@code daysJudged}. */
        DAYS_TICKED,
        /** A weekly goal: the week's {@code value} against the target. */
        WEEK_TOTAL,
        /** A money month's goal: the month's {@code value} so far against the target (FR-MON-11). */
        MONTH_SO_FAR,
        /** A level by a date, such as weight: the week's {@code change}, and where it stands against the line. */
        CHANGE_BY_DATE,
        /** An ongoing level: the week's {@code change}. */
        CHANGE_ONGOING,
        /** Nothing to judge it on this week. */
        NO_DATA
    }

    /**
     * One goal's week (FR-COACH-11).
     *
     * @param value the week's figure: a daily goal's mean, a weekly goal's total, a level's latest
     * @param change a level's change over the week, signed
     * @param aheadOfLine a goal by a date: how far ahead of the line to its target, in the helpful
     *     direction; negative behind it
     * @param days the week's 7 days, first first
     * @param streak the goal's own periods met in a row, shown from 3
     */
    public record RecapGoal(
            UUID id,
            String name,
            GoalKind kind,
            @Schema(nullable = true) String metric,
            TargetComparator comparator,
            BigDecimal target,
            @Schema(nullable = true) BigDecimal targetHigh,
            String unit,
            TargetCadence cadence,
            RecapGoalFigure figure,
            GoalStatus status,
            @Schema(nullable = true) Integer daysMet,
            int daysJudged,
            @Schema(nullable = true) Double value,
            @Schema(nullable = true) Double change,
            @Schema(nullable = true) Double aheadOfLine,
            @Schema(nullable = true) LocalDate due,
            int streak,
            List<RecapDay> days) {}

    /**
     * A day on a goal's card.
     *
     * @param value the day's figure, a habit's 1 or 0; null with no data or before the goal started
     * @param met a goal for each day: met that day; null for other goals or when not judged
     */
    public record RecapDay(
            LocalDate date,
            @Schema(nullable = true) Double value,
            @Schema(nullable = true) Boolean met) {}

    /** Something worth a moment (FR-COACH-11), biggest first. */
    public enum RecapMomentKind {
        GOAL_REACHED,
        /** A milestone on the way to a goal (FR-GOAL-19): {@code count} is its number, {@code value} its figure. */
        MILESTONE_REACHED,
        NEW_LOW,
        NEW_HIGH,
        BEST_WEEK,
        STREAK
    }

    /**
     * A moment.
     *
     * @param value the figure it's about, in {@code unit}: the new low, the best week's figure
     * @param count a streak's length, in the goal's own periods; a milestone's number
     * @param cadence the goal's, so a streak says days or weeks
     */
    public record RecapMoment(
            RecapMomentKind kind,
            UUID goalId,
            String name,
            @Schema(nullable = true) Double value,
            String unit,
            @Schema(nullable = true) Integer count,
            TargetCadence cadence) {}

    /**
     * The week's sessions (FR-COACH-11), from the person's own categories and types (FR-TRN-39).
     *
     * @param days the week's days with a session, first first
     */
    public record RecapSessions(int count, double minutes, List<LocalDate> days, List<RecapCategory> categories) {}

    /** A category's sessions this week, most first. */
    public record RecapCategory(
            String key,
            String name,
            @Schema(nullable = true) String icon,
            int count,
            double minutes,
            List<LocalDate> days,
            List<RecapType> types) {}

    /** A type's sessions this week. */
    public record RecapType(String key, String name, int count, double minutes) {}

    /** Where the week sits against the person's usual. */
    public enum RecapAgainstUsual {
        ABOVE,
        WITHIN,
        BELOW,
        /** Not enough data before the week to know the person's usual. */
        UNKNOWN
    }

    /**
     * One of the person's figures this week (FR-COACH-11), against their own usual: the middle half
     * of their daily figures over the 56 days before the week, as their normal is (FR-TRD-13).
     *
     * @param average the week's daily average
     * @param days the week's days with data
     * @param usualLow the normal's low edge; null without enough data before
     * @param usualHigh the normal's high edge
     * @param usual the middle of the person's figures over those days
     * @param change the week's average less {@code usual}, signed
     */
    public record RecapFigure(
            String metric,
            String name,
            String unit,
            double average,
            int days,
            @Schema(nullable = true) Double usualLow,
            @Schema(nullable = true) Double usualHigh,
            @Schema(nullable = true) Double usual,
            @Schema(nullable = true) Double change,
            RecapAgainstUsual against) {}

    /**
     * Food over the days it was logged this week (FR-COACH-11, FR-TRD-12).
     *
     * @param averageBalance the mean energy balance on the days with one; null with none
     */
    public record RecapFood(
            int daysLogged,
            double averageKcal,
            @Schema(nullable = true) Double averageProtein,
            @Schema(nullable = true) Double averageBalance) {}

    /** What the Next week card says (FR-COACH-11). */
    public enum RecapNextKind {
        /** A weekly goal behind: reach {@code amount} next week, or stay under it for a limit. */
        WEEK_TARGET,
        /**
         * A money month's goal behind: {@code amount} left of the month's limit, or still to go for
         * an at-least goal (FR-MON-11).
         */
        MONTH_LEFT,
        /** A goal for each day behind: {@code amount} on most days. */
        EACH_DAY,
        /** A habit behind: tick it on most days, or {@code amount} days for one N days a week. */
        TICKS,
        /** A goal by a date behind the line by {@code amount}. */
        BACK_TO_LINE,
        /** An ongoing level that isn't moving toward its target. */
        KEEP_MOVING,
        /** Every goal judged went well, and one has a milestone next: {@code amount} by {@code due} (FR-GOAL-20). */
        NEXT_MILESTONE,
        /** Every goal judged went well. */
        KEEP_GOING,
        /** No goals: offer to set them. */
        SET_GOALS,
        /** Goals, but none could be judged this week. */
        NOTHING_JUDGED
    }

    /**
     * The Next week line.
     *
     * @param amount in {@code unit}, always positive; null where the kind has none
     * @param due a goal by a date's due date, or the next milestone's
     */
    public record RecapNext(
            RecapNextKind kind,
            @Schema(nullable = true) UUID goalId,
            @Schema(nullable = true) String name,
            @Schema(nullable = true) Double amount,
            @Schema(nullable = true) String unit,
            @Schema(nullable = true) TargetComparator comparator,
            @Schema(nullable = true) LocalDate due) {}

    /** A week with a story, for Earlier weeks (FR-COACH-11). */
    public record RecapWeekItem(LocalDate weekStart, LocalDate weekEnd, int daysWithData) {}
}
