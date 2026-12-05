package app.relentless.goals;

import app.relentless.goals.GoalsApi.MilestoneState;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.NavigableSet;

/**
 * Milestones on the way to a long goal (FR-GOAL-18, FR-GOAL-19). Pure: plans are worked out and
 * milestones judged from figures passed in, so the rules are tested without a database.
 */
final class Milestones {

    /** The shortest gap between milestones a plan or an edit may have. */
    static final int MIN_GAP_DAYS = 7;

    private Milestones() {}

    /** A point on a goal's line: a figure to be at by a date. */
    record Point(double value, LocalDate due) {}

    /**
     * A milestone as saved.
     *
     * @param plannedOn the day it was planned; it can only be reached after that
     */
    record Saved(double value, LocalDate due, LocalDate plannedOn) {}

    /**
     * A plan: where it starts and the milestones on the way, the last being the goal itself.
     *
     * @param points the milestones in date order; the last is the goal's target on its date
     */
    record Plan(Point start, List<Point> points) {}

    /** Whether a goal's figure is on the far side of {@code mark}, heading from {@code from}. */
    static boolean past(double value, double mark, boolean down) {
        return down ? value <= mark + 1e-9 : value >= mark - 1e-9;
    }

    /**
     * A plan from today's figure to the target: one milestone about every {@code everyWeeks} weeks,
     * between 2 and {@code max} in all, each on the straight line, rounded to {@code step}. Fewer
     * when the steps would round to the same figure.
     */
    static Plan plan(
            double start, LocalDate today, double target, LocalDate due, int everyWeeks, int max, double step) {
        long days = ChronoUnit.DAYS.between(today, due);
        if (days < MIN_GAP_DAYS * 2L) {
            throw new IllegalArgumentException("The goal's date is too close to break it into milestones.");
        }
        // Six months at four weeks is six milestones, not seven: a half rounds down.
        int count = (int) Math.floor(days / (everyWeeks * 7.0) + 0.4);
        count = Math.max(2, Math.min(max, count));
        // Each step must move the figure by at least one rounding step.
        double journey = Math.abs(target - start);
        while (count > 2 && journey / count < step) {
            count--;
        }
        List<Point> points = new ArrayList<>();
        double last = start;
        for (int i = 1; i < count; i++) {
            double value = round(start + (target - start) * i / count, step);
            LocalDate at = today.plusDays(Math.round((double) days * i / count));
            if (value == last || value == target) {
                continue;
            }
            points.add(new Point(value, at));
            last = value;
        }
        points.add(new Point(target, due));
        return new Plan(new Point(start, today), points);
    }

    /** {@code value} to the nearest {@code step}. */
    static double round(double value, double step) {
        return BigDecimal.valueOf(value)
                .divide(BigDecimal.valueOf(step), 0, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(step))
                .doubleValue();
    }

    /**
     * Checks milestones the person set: dates in order, at least a week apart and before the goal's,
     * and figures in order toward the target, none at or past it. Milestones whose dates have passed
     * stay as they were (FR-GOAL-23), so only those from {@code today} on are held to the order of
     * figures: a re-plan from a figure behind a passed-by milestone is fine.
     *
     * @return what's wrong, in words, or null when they're fine
     */
    static String problem(List<Point> milestones, double start, double target, LocalDate due, LocalDate today) {
        boolean down = target < start;
        LocalDate previousDue = null;
        Double previous = null;
        for (Point m : milestones) {
            if (previousDue != null && ChronoUnit.DAYS.between(previousDue, m.due()) < MIN_GAP_DAYS) {
                return "Milestones need to be at least a week apart, in date order.";
            }
            if (ChronoUnit.DAYS.between(m.due(), due) < MIN_GAP_DAYS) {
                return "Each milestone needs to be at least a week before the goal's date.";
            }
            if (past(m.value(), target, down)) {
                return "Each milestone needs to be short of the goal's target.";
            }
            previousDue = m.due();
            if (m.due().isBefore(today)) {
                continue;
            }
            if (previous != null && past(previous, m.value(), down)) {
                return "Milestones need to step toward the target, in order.";
            }
            previous = m.value();
        }
        return null;
    }

    /**
     * How one milestone stands on a day (FR-GOAL-19).
     *
     * @param reachedOn the first day after it was planned that the figure was at or past it on a
     *     day with a real reading; null if not yet
     */
    record Standing(Point point, MilestoneState state, LocalDate reachedOn, boolean last) {

        /** Days reached before its date; negative when late. Null if not reached. */
        Integer daysEarly() {
            return reachedOn == null ? null : (int) ChronoUnit.DAYS.between(reachedOn, point.due());
        }
    }

    /**
     * The milestones and the goal on a day: which are reached, which were passed by, and the next.
     *
     * @param saved the milestones in date order, not the goal itself
     * @param goal the goal's own target and date
     * @param down whether the goal is a figure coming down
     * @param values the goal's figure each day
     * @param readings the days with a real reading behind them
     */
    static List<Standing> standings(
            List<Saved> saved,
            Point goal,
            LocalDate goalPlannedOn,
            boolean down,
            NavigableMap<LocalDate, Double> values,
            NavigableSet<LocalDate> readings,
            LocalDate date) {
        List<Saved> all = new ArrayList<>(saved);
        all.add(new Saved(goal.value(), goal.due(), goalPlannedOn));
        List<Standing> found = new ArrayList<>();
        boolean nextFound = false;
        for (int i = 0; i < all.size(); i++) {
            Saved m = all.get(i);
            boolean last = i == all.size() - 1;
            LocalDate reachedOn = reachedOn(m, down, values, readings, date);
            MilestoneState state;
            if (reachedOn != null) {
                state = MilestoneState.REACHED;
            } else if (!last && m.due().isBefore(date)) {
                state = MilestoneState.PASSED;
            } else if (!nextFound) {
                state = MilestoneState.NEXT;
                nextFound = true;
            } else {
                state = MilestoneState.AHEAD;
            }
            found.add(new Standing(new Point(m.value(), m.due()), state, reachedOn, last));
        }
        return found;
    }

    private static LocalDate reachedOn(
            Saved m,
            boolean down,
            NavigableMap<LocalDate, Double> values,
            NavigableSet<LocalDate> readings,
            LocalDate date) {
        LocalDate from = m.plannedOn();
        if (from.isAfter(date)) {
            return null;
        }
        for (LocalDate day : readings.subSet(from, true, date, true)) {
            Double v = values.get(day);
            if (v != null && past(v, m.value(), down)) {
                return day;
            }
        }
        return null;
    }

    /**
     * The stretch of the line a goal is judged on (FR-GOAL-19): from the point before the next
     * milestone to the next one.
     *
     * @param start where the line starts: the plan's start
     * @return the point before and the next; null when none is next (all reached)
     */
    static Point[] stretch(Point start, List<Standing> standings) {
        Point before = start;
        for (Standing s : standings) {
            if (s.state() == MilestoneState.NEXT) {
                return new Point[] {before, s.point()};
            }
            // A milestone before the plan's start belongs to an earlier plan.
            if (!s.point().due().isBefore(start.due())) {
                before = s.point();
            }
        }
        return null;
    }

    /** The figure's change a week over the last {@code weeks} weeks, from the first and last values. */
    static Double ratePerWeek(NavigableMap<LocalDate, Double> values, LocalDate date, int weeks) {
        Map.Entry<LocalDate, Double> now = values.floorEntry(date);
        Map.Entry<LocalDate, Double> then = values.ceilingEntry(date.minusWeeks(weeks));
        if (now == null || then == null || !then.getKey().isBefore(now.getKey())) {
            return null;
        }
        long days = ChronoUnit.DAYS.between(then.getKey(), now.getKey());
        if (days < 21) {
            return null;
        }
        return (now.getValue() - then.getValue()) / (days / 7.0);
    }

    /**
     * Two or three dates for an ongoing goal to be broken down by (FR-GOAL-18): paces stepped from
     * the person's own rate when it's heading toward the target, or spans of the gap otherwise.
     * Each is at least {@code minWeeks} away and at most two years.
     */
    static List<Pace> paces(double now, double target, Double ownRate, LocalDate today, int minWeeks) {
        double gap = target - now;
        List<Pace> found = new ArrayList<>();
        if (Math.abs(gap) < 1e-9) {
            return found;
        }
        boolean heading = ownRate != null && Math.signum(ownRate) == Math.signum(gap) && Math.abs(ownRate) > 1e-9;
        if (heading) {
            for (double f : new double[] {0.75, 1.0, 1.25}) {
                double rate = ownRate * f;
                long weeks = Math.round(gap / rate);
                add(found, today, weeks, gap, minWeeks, f == 1.0);
            }
        }
        if (found.size() < 2) {
            found.clear();
            for (long weeks : new long[] {12, 26, 52}) {
                add(found, today, weeks, gap, minWeeks, false);
            }
        }
        return found;
    }

    private static void add(List<Pace> found, LocalDate today, long weeks, double gap, int minWeeks, boolean own) {
        if (weeks < minWeeks || weeks > 104) {
            return;
        }
        LocalDate due = today.plusWeeks(weeks);
        if (found.stream().anyMatch(p -> p.due().equals(due))) {
            return;
        }
        found.add(new Pace(gap / weeks, due, own));
    }

    /**
     * A pace an ongoing goal could be broken down at.
     *
     * @param perWeek the change a week, signed
     * @param own whether it's the person's own rate over the last 8 weeks
     */
    record Pace(double perWeek, LocalDate due, boolean own) {}
}
