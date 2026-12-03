package app.relentless.goals;

import app.relentless.goals.GoalsApi.GoalProgress;
import app.relentless.goals.GoalsApi.GoalStatus;
import java.util.List;

/**
 * How one goal went over a week (FR-COACH-11), for Your week. Worked out by code from the same
 * figures goal progress judges, with nothing estimated or filled in.
 *
 * @param progress the goal as it stood on the week's last day (FR-GOAL-04)
 * @param weekStatus how the week went: for a goal for each day, {@code DONE} when met on every day
 *     judged, {@code ON_TRACK} when met on most of them, {@code BEHIND} otherwise; for a weekly goal,
 *     the week's own status; for a goal by a date or ongoing, its status on the last day. {@code
 *     NO_DATA} or {@code TOO_EARLY} when nothing could be judged.
 * @param daysMet a goal for each day: the days met; null for other goals
 * @param daysJudged a goal for each day: the days that could be judged (not before it started,
 *     and not without data)
 * @param dayValues the week's 7 days, first first: each day's figure, a habit's 1 or 0, or null
 *     with no data or before the goal started
 * @param dayStatuses a goal for each day: each day's status, null before it started; empty for
 *     other goals
 * @param weekFigure the week's figure: a daily goal's mean over the days with data, a weekly goal's
 *     total (or mean, for a level), a level's latest value; null with no data
 * @param change a level by a date or ongoing: the value on the week's last day less the value a week
 *     before, signed; null otherwise or without both
 * @param aheadOfLine a goal by a date: how far it is ahead of the line from its start to its target,
 *     in the helpful direction (negative behind it); null otherwise
 * @param streak the goal's own periods met in a row up to the week's end: days for a goal for each
 *     day, weeks for a weekly goal; 0 for a level
 * @param streakReached the largest streak worth a moment (3, 5, 10 or a multiple of 10) the goal
 *     reached during the week; 0 for none
 * @param bestWeek the week's figure is the best of any full week since the goal started, with at
 *     least two weeks before it to beat
 * @param newLow a level heading down reached its lowest figure since the goal started
 * @param newHigh a level heading up reached its highest figure since the goal started
 * @param reached a goal by a date reached its target this week
 */
public record GoalWeek(
        GoalProgress progress,
        GoalStatus weekStatus,
        Integer daysMet,
        int daysJudged,
        List<Double> dayValues,
        List<GoalStatus> dayStatuses,
        Double weekFigure,
        Double change,
        Double aheadOfLine,
        int streak,
        int streakReached,
        boolean bestWeek,
        boolean newLow,
        boolean newHigh,
        boolean reached) {

    /** Whether the week went well: done or on track. */
    public boolean onTrack() {
        return weekStatus == GoalStatus.DONE || weekStatus == GoalStatus.ON_TRACK;
    }

    /** Whether the week could be judged at all. */
    public boolean judged() {
        return onTrack() || weekStatus == GoalStatus.BEHIND || weekStatus == GoalStatus.OFF_TRACK;
    }
}
