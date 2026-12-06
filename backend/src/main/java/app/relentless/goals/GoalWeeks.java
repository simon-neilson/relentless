package app.relentless.goals;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.goals.GoalsApi.GoalProgress;
import app.relentless.goals.GoalsApi.GoalStatus;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.function.Function;

/**
 * How a goal went over a week (FR-COACH-11): the days met, the week's figure, its streak and
 * anything worth a moment. Pure maths over the figures {@link GoalsService#prepare} read.
 */
final class GoalWeeks {

    /** Weeks a best week is looked for over, at most. */
    static final int BEST_WEEKS = 52;

    /** Full weeks before this one needed for a best week to mean anything. */
    static final int BEST_MIN_WEEKS = 2;

    /** Periods a streak is counted back over, at most. */
    static final int STREAK_LIMIT = 400;

    /** Streaks worth a moment, besides every multiple of 10. */
    static final Set<Integer> STREAK_MOMENTS = Set.of(3, 5);

    private static final Set<GoalStatus> JUDGED =
            Set.of(GoalStatus.DONE, GoalStatus.ON_TRACK, GoalStatus.BEHIND, GoalStatus.OFF_TRACK);

    private GoalWeeks() {}

    static GoalWeek of(GoalsService.Prepared p, GoalProgress end, LocalDate weekStart) {
        LocalDate weekEnd = weekStart.plusDays(6);
        GoalMaths.Spec spec = p.spec();
        GoalMaths.Days days = p.days();
        List<Double> values = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            LocalDate day = weekStart.plusDays(i);
            Double v = days.values().get(day);
            if (v == null && p.habit() && !day.isBefore(p.startedOn())) {
                v = 0.0;
            }
            values.add(day.isBefore(p.startedOn()) && spec.cadence() != TargetCadence.ONGOING ? null : v);
        }
        if (!p.measurable()) {
            return new GoalWeek(
                    end, end.status(), null, 0, values, List.of(), null, null, null, 0, 0, false, false, false, false);
        }
        return switch (spec.cadence()) {
            case DAILY -> daily(p, end, weekStart, values);
            case WEEKLY -> weekly(p, end, weekEnd, values);
            case MONTHLY -> monthly(p, end, weekEnd, values);
            case BY_DATE, ONGOING -> level(p, end, weekStart, values);
        };
    }

    private static GoalWeek daily(GoalsService.Prepared p, GoalProgress end, LocalDate weekStart, List<Double> values) {
        GoalMaths.Spec spec = p.spec();
        GoalMaths.Days days = p.days();
        List<GoalStatus> statuses = new ArrayList<>();
        int met = 0;
        int judged = 0;
        for (int i = 0; i < 7; i++) {
            LocalDate day = weekStart.plusDays(i);
            if (day.isBefore(p.startedOn())) {
                statuses.add(null);
                continue;
            }
            GoalStatus status = GoalMaths.judge(spec, days, day).status();
            statuses.add(status);
            if (JUDGED.contains(status)) {
                judged++;
                if (status == GoalStatus.DONE || status == GoalStatus.ON_TRACK) {
                    met++;
                }
            }
        }
        GoalStatus week;
        if (judged == 0) {
            week = GoalStatus.NO_DATA;
        } else if (met == judged) {
            week = GoalStatus.DONE;
        } else if (met * 2 > judged) {
            week = GoalStatus.ON_TRACK;
        } else {
            week = GoalStatus.BEHIND;
        }
        LocalDate weekEnd = weekStart.plusDays(6);
        int streak = run(p, weekEnd);
        int reachedStreak = 0;
        for (int i = 0; i < 7; i++) {
            int r = i == 6 ? streak : run(p, weekStart.plusDays(i));
            if (worthAMoment(r)) {
                reachedStreak = Math.max(reachedStreak, r);
            }
        }
        Double figure = p.habit() ? Double.valueOf(met) : mean(days.values().subMap(weekStart, true, weekEnd, true));
        boolean best = !p.habit()
                && spec.additive()
                && best(p, weekStart, d -> mean(days.values().subMap(d, true, d.plusDays(6), true)), figure);
        return new GoalWeek(
                end,
                week,
                met,
                judged,
                values,
                statuses,
                figure,
                null,
                null,
                streak,
                reachedStreak,
                best,
                false,
                false,
                false);
    }

    private static GoalWeek weekly(GoalsService.Prepared p, GoalProgress end, LocalDate weekEnd, List<Double> values) {
        GoalMaths.Spec spec = p.spec();
        GoalMaths.Days days = p.days();
        GoalMaths.Judgement j = GoalMaths.judge(spec, days, weekEnd);
        int streak = 0;
        LocalDate at = weekEnd;
        while (streak < STREAK_LIMIT && !at.minusDays(6).isBefore(p.startedOn())) {
            GoalStatus s = GoalMaths.judge(spec, days, at).status();
            if (s != GoalStatus.DONE) {
                break;
            }
            streak++;
            at = at.minusWeeks(1);
        }
        boolean best = spec.additive()
                && !p.habit()
                && best(
                        p,
                        weekEnd.minusDays(6),
                        d -> GoalMaths.judge(spec, days, d.plusDays(6)).value(),
                        j.value());
        return new GoalWeek(
                end,
                j.status(),
                null,
                0,
                values,
                List.of(),
                j.value(),
                null,
                null,
                streak,
                worthAMoment(streak) ? streak : 0,
                best,
                false,
                false,
                false);
    }

    /** A money month's goal at the week's end: the month so far, judged on its pace (FR-MON-11). */
    private static GoalWeek monthly(GoalsService.Prepared p, GoalProgress end, LocalDate weekEnd, List<Double> values) {
        GoalMaths.Judgement j = GoalMaths.judge(p.spec(), p.days(), weekEnd);
        return new GoalWeek(
                end, j.status(), null, 0, values, List.of(), j.value(), null, null, 0, 0, false, false, false, false);
    }

    private static GoalWeek level(GoalsService.Prepared p, GoalProgress end, LocalDate weekStart, List<Double> values) {
        GoalMaths.Spec spec = p.spec();
        GoalMaths.Days days = p.days();
        LocalDate weekEnd = weekStart.plusDays(6);
        NavigableMap<LocalDate, Double> all = days.values();
        boolean readThisWeek = days.readIn(weekStart, weekEnd);
        Double now = readThisWeek ? floor(all, weekEnd) : null;
        Double before = floor(all, weekStart.minusDays(1));
        Double change = now != null && before != null ? round(now - before) : null;
        Double ahead = null;
        boolean down = isDown(p, all);
        if (end.expected() != null && end.value() != null && spec.cadence() == TargetCadence.BY_DATE) {
            ahead = round(down ? end.expected() - end.value() : end.value() - end.expected());
        }
        boolean reached = spec.cadence() == TargetCadence.BY_DATE
                && end.status() == GoalStatus.DONE
                && GoalMaths.judge(spec, days, weekStart.minusDays(1)).status() != GoalStatus.DONE;
        boolean newLow = false;
        boolean newHigh = false;
        if (readThisWeek && !spec.additive()) {
            Double low = extreme(all, days, weekStart, weekEnd, true);
            Double high = extreme(all, days, weekStart, weekEnd, false);
            Double lowBefore = extreme(all, days, p.startedOn(), weekStart.minusDays(1), true);
            Double highBefore = extreme(all, days, p.startedOn(), weekStart.minusDays(1), false);
            newLow = down && low != null && lowBefore != null && low < lowBefore;
            newHigh = !down && high != null && highBefore != null && high > highBefore;
        }
        return new GoalWeek(
                end,
                end.status(),
                null,
                0,
                values,
                List.of(),
                now,
                change,
                ahead,
                0,
                0,
                false,
                newLow,
                newHigh,
                reached);
    }

    /**
     * A weekly goal's figure for each week from the one holding {@code from} to the one holding
     * {@code to} (no later than today), for its chart (FR-GOAL-16). Empty for any other goal.
     */
    static List<GoalsApi.GoalChartWeek> chart(GoalsService.Prepared p, LocalDate from, LocalDate to) {
        if (!p.measurable() || p.spec().cadence() != TargetCadence.WEEKLY) {
            return List.of();
        }
        LocalDate today = p.days().today();
        LocalDate last = to.isAfter(today) ? today : to;
        List<GoalsApi.GoalChartWeek> weeks = new ArrayList<>();
        for (LocalDate start = GoalMaths.weekOf(from, p.days().weekStart());
                !start.isAfter(last);
                start = start.plusWeeks(1)) {
            LocalDate end = start.plusDays(6);
            Double value = GoalMaths.judge(p.spec(), p.days(), end).value();
            weeks.add(new GoalsApi.GoalChartWeek(start, value, !end.isBefore(today)));
        }
        return weeks;
    }

    /** Whether a streak this long plays a moment: 3, 5, 10 or any multiple of 10. */
    static boolean worthAMoment(int streak) {
        return STREAK_MOMENTS.contains(streak) || (streak >= 10 && streak % 10 == 0);
    }

    /** A goal for each day: its run up to the day, ticked days for a habit. */
    private static int run(GoalsService.Prepared p, LocalDate date) {
        return p.habit() ? GoalMaths.streak(p.days(), date) : dailyStreak(p, date);
    }

    /** A goal for each day: days met in a row up to the day. */
    private static int dailyStreak(GoalsService.Prepared p, LocalDate date) {
        int run = 0;
        LocalDate at = date;
        while (run < STREAK_LIMIT && !at.isBefore(p.startedOn())) {
            GoalStatus s = GoalMaths.judge(p.spec(), p.days(), at).status();
            if (s != GoalStatus.DONE && s != GoalStatus.ON_TRACK) {
                break;
            }
            run++;
            at = at.minusDays(1);
        }
        return run;
    }

    /**
     * Whether {@code figure} beats every full week's figure since the goal started, in the
     * direction that helps it, with at least {@link #BEST_MIN_WEEKS} weeks to beat.
     */
    private static boolean best(
            GoalsService.Prepared p, LocalDate weekStart, Function<LocalDate, Double> figureOf, Double figure) {
        TargetComparator c = p.spec().comparator();
        if (figure == null || (c != TargetComparator.AT_LEAST && c != TargetComparator.AT_MOST)) {
            return false;
        }
        boolean higher = c == TargetComparator.AT_LEAST;
        int weeks = 0;
        for (int i = 1; i <= BEST_WEEKS; i++) {
            LocalDate start = weekStart.minusWeeks(i);
            if (start.isBefore(p.startedOn())) {
                break;
            }
            Double other = figureOf.apply(start);
            if (other == null) {
                continue;
            }
            weeks++;
            if (higher ? other >= figure : other <= figure) {
                return false;
            }
        }
        return weeks >= BEST_MIN_WEEKS;
    }

    /** Whether a level goal is heading down: its target is under where it started. */
    private static boolean isDown(GoalsService.Prepared p, NavigableMap<LocalDate, Double> all) {
        Map.Entry<LocalDate, Double> start = all.floorEntry(p.startedOn());
        if (start == null) {
            start = all.ceilingEntry(p.startedOn());
        }
        if (start == null) {
            return p.spec().comparator() == TargetComparator.AT_MOST;
        }
        return p.spec().target() < start.getValue();
    }

    /** The lowest or highest figure on days with a real reading, from one day to another. */
    private static Double extreme(
            NavigableMap<LocalDate, Double> all, GoalMaths.Days days, LocalDate from, LocalDate to, boolean lowest) {
        if (from.isAfter(to)) {
            return null;
        }
        List<Double> found = new ArrayList<>();
        for (Map.Entry<LocalDate, Double> e : all.subMap(from, true, to, true).entrySet()) {
            if (days.readings().contains(e.getKey())) {
                found.add(e.getValue());
            }
        }
        if (found.isEmpty()) {
            return null;
        }
        return lowest ? Collections.min(found) : Collections.max(found);
    }

    private static Double floor(NavigableMap<LocalDate, Double> values, LocalDate date) {
        Map.Entry<LocalDate, Double> e = values.floorEntry(date);
        return e == null ? null : e.getValue();
    }

    private static Double mean(Map<LocalDate, Double> values) {
        if (values.isEmpty()) {
            return null;
        }
        return round(values.values().stream()
                .mapToDouble(Double::doubleValue)
                .average()
                .orElse(0));
    }

    private static Double round(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
