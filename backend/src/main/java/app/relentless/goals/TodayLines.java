package app.relentless.goals;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.goals.GoalsApi.GoalKind;
import app.relentless.goals.GoalsApi.GoalProgress;
import app.relentless.goals.GoalsApi.GoalStatus;
import app.relentless.goals.GoalsApi.TodayLine;
import app.relentless.goals.GoalsApi.TodayLineFix;
import app.relentless.goals.GoalsApi.TodayLineItem;
import app.relentless.goals.GoalsApi.TodayLineKind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Today's line (FR-GOAL-13): how the day stands, worked out by code from goal progress, with no AI,
 * so it costs nothing and is there as soon as Today opens. The phone and the web word it from
 * their strings files, so they say the same.
 */
final class TodayLines {

    /** At most this many goals are named. */
    static final int NAMED = 2;

    private static final Set<GoalStatus> FINE = Set.of(GoalStatus.ON_TRACK, GoalStatus.DONE);
    private static final Set<GoalStatus> WRONG = Set.of(GoalStatus.OFF_TRACK, GoalStatus.BEHIND);
    private static final Set<GoalStatus> UNKNOWN = Set.of(GoalStatus.TOO_EARLY, GoalStatus.NO_DATA);

    private TodayLines() {}

    /** The line for the day's goals, in the user's order. */
    static TodayLine of(List<GoalProgress> goals) {
        List<GoalProgress> shown = goals.stream()
                .filter(g -> g.showOnToday() && g.status() != GoalStatus.PAUSED)
                .toList();
        if (shown.isEmpty()) {
            return new TodayLine(TodayLineKind.NO_GOALS, 0, 0, List.of(), null);
        }
        int onTrack =
                (int) shown.stream().filter(g -> FINE.contains(g.status())).count();
        TodayLineItem missing = shown.stream()
                .filter(g -> UNKNOWN.contains(g.status()))
                .findFirst()
                .map(TodayLines::item)
                .orElse(null);

        // Worst first: off track, then behind, each by how far off; then those still to go
        // today or this week, nearest to done first.
        List<GoalProgress> attention = new ArrayList<>(shown.stream()
                .filter(g -> WRONG.contains(g.status()))
                .sorted(Comparator.comparing((GoalProgress g) -> g.status() != GoalStatus.OFF_TRACK)
                        .thenComparing(Comparator.comparingDouble(GoalProgress::severity)
                                .reversed()))
                .toList());
        shown.stream()
                .filter(g -> g.status() == GoalStatus.TO_GO)
                .sorted(Comparator.comparingDouble(GoalProgress::progress).reversed())
                .forEach(attention::add);
        if (!attention.isEmpty()) {
            List<TodayLineItem> items =
                    attention.stream().limit(NAMED).map(TodayLines::item).toList();
            return new TodayLine(TodayLineKind.ATTENTION, shown.size(), onTrack, items, null);
        }
        if (onTrack == 0) {
            return new TodayLine(TodayLineKind.WAITING, shown.size(), 0, List.of(), missing);
        }
        return new TodayLine(TodayLineKind.ON_TRACK, shown.size(), onTrack, List.of(), missing);
    }

    /** The goal with what would put it right today, from its figure and target. */
    static TodayLineItem item(GoalProgress goal) {
        Fix fix = fix(goal);
        return new TodayLineItem(
                goal.id(),
                goal.name(),
                goal.status(),
                fix.kind(),
                fix.amount(),
                goal.unit(),
                fix.kind() == TodayLineFix.ABOVE_LINE || fix.kind() == TodayLineFix.BELOW_LINE ? goal.due() : null);
    }

    private record Fix(TodayLineFix kind, Double amount) {
        static Fix of(TodayLineFix kind) {
            return new Fix(kind, null);
        }
    }

    private static Fix fix(GoalProgress goal) {
        switch (goal.status()) {
            case NO_DATA -> {
                return Fix.of(TodayLineFix.NO_DATA);
            }
            case TOO_EARLY -> {
                return Fix.of(TodayLineFix.TOO_EARLY);
            }
            default -> {
                // Worked out below.
            }
        }
        if (goal.kind() == GoalKind.HABIT) {
            if (goal.cadence() == TargetCadence.WEEKLY) {
                double left = goal.target().doubleValue() - orZero(goal.value());
                return left > 0 ? new Fix(TodayLineFix.SHORT_THIS_WEEK, left) : Fix.of(TodayLineFix.STATUS);
            }
            return Boolean.TRUE.equals(goal.ticked()) ? Fix.of(TodayLineFix.STATUS) : Fix.of(TodayLineFix.TICK_TODAY);
        }
        Double value = goal.value();
        if (value == null) {
            return Fix.of(TodayLineFix.STATUS);
        }
        double low = goal.target().doubleValue();
        double high = goal.comparator() == TargetComparator.BETWEEN && goal.targetHigh() != null
                ? goal.targetHigh().doubleValue()
                : low;
        return byCadence(goal, value, low, high);
    }

    /** What would put a measured goal right, by its period. */
    private static Fix byCadence(GoalProgress goal, double value, double low, double high) {
        return switch (goal.cadence()) {
            case DAILY ->
                // Short on an open day is still to go; on a closed one, such as a night's sleep
                // once it's in, it's final.
                gap(
                        value,
                        low,
                        high,
                        goal.comparator(),
                        goal.status() == GoalStatus.TO_GO ? TodayLineFix.SHORT_TODAY : TodayLineFix.SHORT_FINAL,
                        TodayLineFix.OVER_TODAY);
            case WEEKLY ->
                // A weekly total carries the week's pace; a weekly average, such as a night's
                // sleep, has none.
                goal.expected() != null
                        ? gap(
                                value,
                                low,
                                high,
                                goal.comparator(),
                                TodayLineFix.SHORT_THIS_WEEK,
                                TodayLineFix.OVER_THIS_WEEK)
                        : gap(
                                value,
                                low,
                                high,
                                goal.comparator(),
                                TodayLineFix.UNDER_A_DAY_THIS_WEEK,
                                TodayLineFix.OVER_A_DAY_THIS_WEEK);
            case MONTHLY ->
                gap(value, low, high, goal.comparator(), TodayLineFix.SHORT_THIS_MONTH, TodayLineFix.OVER_THIS_MONTH);
            case BY_DATE -> {
                Double line = goal.expected();
                if (line == null || Math.abs(value - line) < 1e-9) {
                    yield Fix.of(TodayLineFix.STATUS);
                }
                yield value > line
                        ? new Fix(TodayLineFix.ABOVE_LINE, value - line)
                        : new Fix(TodayLineFix.BELOW_LINE, line - value);
            }
            case ONGOING ->
                gap(value, low, high, goal.comparator(), TodayLineFix.BELOW_TARGET, TodayLineFix.ABOVE_TARGET);
        };
    }

    /** How far a figure is short of, or over, its target. */
    private static Fix gap(
            double value,
            double low,
            double high,
            TargetComparator comparator,
            TodayLineFix short_,
            TodayLineFix over) {
        boolean underOk = comparator == TargetComparator.AT_MOST;
        boolean overOk = comparator == TargetComparator.AT_LEAST;
        if (value < low - 1e-9 && !underOk) {
            return new Fix(short_, low - value);
        }
        if (value > high + 1e-9 && !overOk) {
            return new Fix(over, value - high);
        }
        return Fix.of(TodayLineFix.STATUS);
    }

    private static double orZero(Double value) {
        return value == null ? 0 : value;
    }
}
