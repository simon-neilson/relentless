package app.relentless.goals;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.goals.GoalsApi.GoalStatus;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;

/**
 * How a goal is judged on a day (FR-GOAL-04). Pure: the figures come in, the judgement goes out, so
 * the rules are tested without a database.
 *
 * <p>A habit is a goal whose daily figure is 1 on a ticked day: a daily habit is "at least 1 a
 * day", and one for N days a week is "at least N a week".
 */
final class GoalMaths {

    /** Within this share of the target counts as "about" the target. */
    static final double ABOUT = 0.05;

    /** Past this severity a goal is off track rather than behind. */
    static final double OFF_TRACK_FROM = 0.5;

    /** A by-date goal isn't judged behind in its first week. */
    static final int SETTLING_DAYS = 7;

    /** How many earlier periods the history holds. */
    static final int HISTORY = 7;

    private GoalMaths() {}

    /**
     * What a goal aims for.
     *
     * @param additive the figure adds up over days (food, steps, ticks) rather than being a level
     *     (weight, heart rate)
     * @param startedOn the day the goal started from: its first valid day, or the day it was added
     * @param due a by-date goal's due date
     * @param counted a day with no figure counts as 0, as an unticked habit day does
     */
    record Spec(
            TargetComparator comparator,
            double target,
            Double targetHigh,
            TargetCadence cadence,
            boolean additive,
            LocalDate startedOn,
            LocalDate due,
            boolean counted) {}

    /**
     * The day's figures and where they stand.
     *
     * @param values each day's figure; a missing day has no data
     * @param today the user's today: it and later days are still open
     */
    record Days(NavigableMap<LocalDate, Double> values, LocalDate today, DayOfWeek weekStart) {

        boolean open(LocalDate date) {
            return !date.isBefore(today);
        }
    }

    /** The judgement, as {@link GoalsApi.GoalProgress} carries it. */
    record Judgement(
            Double value,
            GoalStatus status,
            double severity,
            double progress,
            LocalDate from,
            LocalDate to,
            Double expected,
            Double start,
            Double neededPerWeek) {}

    /** The goal on a day, with the 7 periods before it. */
    static Judgement judge(Spec spec, Days days, LocalDate date) {
        return switch (spec.cadence()) {
            case DAILY -> daily(spec, days, date);
            case WEEKLY -> weekly(spec, days, date);
            case BY_DATE -> byDate(spec, days, date);
            case ONGOING -> ongoing(spec, days, date);
        };
    }

    /** The statuses of the periods before the day's, oldest first, leaving out any before the start. */
    static List<GoalStatus> history(Spec spec, Days days, LocalDate date) {
        List<GoalStatus> found = new ArrayList<>();
        for (int i = HISTORY; i >= 1; i--) {
            LocalDate at = switch (spec.cadence()) {
                case DAILY -> date.minusDays(i);
                case WEEKLY -> weekOf(date.minusWeeks(i), days.weekStart()).plusDays(6);
                case BY_DATE, ONGOING -> date.minusWeeks(i);
            };
            LocalDate periodStart = spec.cadence() == TargetCadence.WEEKLY ? at.minusDays(6) : at;
            if (spec.startedOn() != null
                    && periodStart.isBefore(spec.startedOn())
                    && spec.cadence() != TargetCadence.ONGOING) {
                continue;
            }
            found.add(judge(spec, days, at).status());
        }
        return found;
    }

    /** A habit's run of ticked days up to the day; an open day not yet ticked doesn't break it. */
    static int streak(Days days, LocalDate date) {
        LocalDate at = date;
        if (!ticked(days, at) && days.open(at)) {
            at = at.minusDays(1);
        }
        int run = 0;
        while (ticked(days, at) && run < 3660) {
            run++;
            at = at.minusDays(1);
        }
        return run;
    }

    private static boolean ticked(Days days, LocalDate date) {
        Double v = days.values().get(date);
        return v != null && v > 0;
    }

    private static Judgement daily(Spec spec, Days days, LocalDate date) {
        Double value = days.values().get(date);
        boolean open = days.open(date);
        if (value == null
                && (spec.counted() || (spec.additive() && (open || spec.comparator() == TargetComparator.AT_MOST)))) {
            // Nothing yet on an open day is 0 so far, and nothing at all under a limit keeps it. A
            // closed day with nothing logged otherwise reads as no data, never as zero (§5.5).
            value = 0.0;
        }
        if (value == null) {
            return none(date, date);
        }
        Point point = point(spec, value, open);
        return new Judgement(value, point.status, point.severity, fill(spec, value), date, date, null, null, null);
    }

    private static Judgement weekly(Spec spec, Days days, LocalDate date) {
        LocalDate from = weekOf(date, days.weekStart());
        LocalDate to = from.plusDays(6);
        boolean open = days.open(date) || date.isBefore(to);
        Map<LocalDate, Double> week = days.values().subMap(from, true, date, true);
        if (!spec.additive()) {
            if (week.isEmpty()) {
                return none(from, to);
            }
            double mean = week.values().stream()
                    .mapToDouble(Double::doubleValue)
                    .average()
                    .orElse(0);
            Point point = point(spec, mean, open);
            return new Judgement(mean, point.status, point.severity, fill(spec, mean), from, to, null, null, null);
        }
        double value = week.values().stream().mapToDouble(Double::doubleValue).sum();
        double t = spec.target();
        if (spec.comparator() == TargetComparator.EQUAL || spec.comparator() == TargetComparator.BETWEEN) {
            Point point = point(spec, value, open);
            return new Judgement(value, point.status, point.severity, fill(spec, value), from, to, null, null, null);
        }
        long elapsed = ChronoUnit.DAYS.between(from, date) + 1;
        double share = Math.min(1, (days.open(date) ? elapsed - 0.5 : elapsed) / 7.0);
        double expected = t * share;
        GoalStatus status;
        double severity = 0;
        if (spec.comparator() == TargetComparator.AT_LEAST) {
            if (value >= t) {
                status = GoalStatus.DONE;
            } else if (!open) {
                severity = clamp((t - value) / safe(t));
                status = offOrBehind(severity);
            } else if (value + 1e-9 >= expected || elapsed <= 1) {
                status = value == 0 && elapsed <= 1 ? GoalStatus.TO_GO : GoalStatus.ON_TRACK;
            } else {
                severity = clamp((expected - value) / safe(t));
                status = offOrBehind(severity);
            }
        } else {
            if (value > t) {
                severity = clamp(OFF_TRACK_FROM + (value - t) / safe(t));
                status = GoalStatus.OFF_TRACK;
            } else if (!open) {
                status = GoalStatus.DONE;
            } else if (value > expected + 1e-9) {
                severity = clamp((value - expected) / safe(t));
                status = GoalStatus.BEHIND;
                severity = Math.min(severity, OFF_TRACK_FROM - 0.01);
            } else {
                status = GoalStatus.ON_TRACK;
            }
        }
        return new Judgement(value, status, severity, fill(spec, value), from, to, expected, null, null);
    }

    private static Judgement byDate(Spec spec, Days days, LocalDate date) {
        LocalDate startDay = spec.startedOn();
        LocalDate due = spec.due();
        if (startDay == null || due == null || date.isBefore(startDay)) {
            return new Judgement(null, GoalStatus.TOO_EARLY, 0, 0, startDay, due, null, null, null);
        }
        Map.Entry<LocalDate, Double> startEntry = days.values().floorEntry(startDay);
        if (startEntry == null) {
            startEntry = days.values().ceilingEntry(startDay);
        }
        Map.Entry<LocalDate, Double> nowEntry = days.values().floorEntry(date);
        if (startEntry == null || nowEntry == null || nowEntry.getKey().isBefore(startEntry.getKey())) {
            return none(startDay, due);
        }
        double start = startEntry.getValue();
        double now = nowEntry.getValue();
        double t = spec.target();
        boolean down = t < start;
        double journey = Math.abs(start - t);
        double progress = journey == 0 ? 1 : clamp((down ? start - now : now - start) / journey);
        long total = Math.max(1, ChronoUnit.DAYS.between(startDay, due));
        long gone = ChronoUnit.DAYS.between(startDay, date);
        double expected = start + (t - start) * Math.min(1, (double) gone / total);
        long left = ChronoUnit.DAYS.between(date, due);
        Double needed = left > 0 ? (t - now) / (left / 7.0) : null;
        boolean reached = down ? now <= t : now >= t;
        if (reached) {
            return new Judgement(now, GoalStatus.DONE, 0, 1, startDay, due, expected, start, needed);
        }
        if (date.isAfter(due)) {
            return new Judgement(now, GoalStatus.OFF_TRACK, 1, progress, startDay, due, t, start, null);
        }
        boolean ahead = down ? now <= expected + 1e-9 : now >= expected - 1e-9;
        if (ahead) {
            return new Judgement(now, GoalStatus.ON_TRACK, 0, progress, startDay, due, expected, start, needed);
        }
        if (gone < SETTLING_DAYS) {
            return new Judgement(now, GoalStatus.TOO_EARLY, 0, progress, startDay, due, expected, start, needed);
        }
        double severity = journey == 0 ? 1 : clamp(Math.abs(now - expected) / journey * 4);
        return new Judgement(now, offOrBehind(severity), severity, progress, startDay, due, expected, start, needed);
    }

    private static Judgement ongoing(Spec spec, Days days, LocalDate date) {
        LocalDate from = date.minusDays(6);
        Map<LocalDate, Double> window = days.values().subMap(from, true, date, true);
        List<Double> complete = window.entrySet().stream()
                .filter(e -> !days.open(e.getKey()) || !spec.additive())
                .map(Map.Entry::getValue)
                .toList();
        if (complete.isEmpty()) {
            return none(from, date);
        }
        double mean =
                complete.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        Point point = point(spec, mean, false);
        GoalStatus status = point.status == GoalStatus.DONE ? GoalStatus.ON_TRACK : point.status;
        if (point.status == GoalStatus.DONE || spec.additive() || spec.startedOn() == null) {
            return new Judgement(mean, status, point.severity, fill(spec, mean), from, date, null, null, null);
        }
        // A level still short of its target, such as weight: the bar shows how much of the way from
        // where it started has been covered, not the figure over the target, which looks full.
        Map.Entry<LocalDate, Double> startEntry = days.values().ceilingEntry(spec.startedOn());
        if (startEntry == null || startEntry.getKey().isAfter(date)) {
            return new Judgement(mean, status, point.severity, 0, from, date, null, null, null);
        }
        double start = startEntry.getValue();
        double t = spec.target();
        double journey = Math.abs(start - t);
        boolean down = t < start;
        double progress = journey == 0 ? 0 : clamp((down ? start - mean : mean - start) / journey);
        return new Judgement(mean, status, point.severity, progress, from, date, null, start, null);
    }

    private record Point(GoalStatus status, double severity) {}

    /** One figure against the target, as a day or week sees it. */
    private static Point point(Spec spec, double value, boolean open) {
        double t = spec.target();
        return switch (spec.comparator()) {
            case AT_LEAST -> {
                if (value >= t) {
                    yield new Point(GoalStatus.DONE, 0);
                }
                if (open) {
                    yield new Point(GoalStatus.TO_GO, 0);
                }
                double severity = clamp((t - value) / safe(t) * 2);
                yield new Point(offOrBehind(severity), severity);
            }
            case AT_MOST -> {
                if (value <= t) {
                    yield new Point(open ? GoalStatus.ON_TRACK : GoalStatus.DONE, 0);
                }
                double severity = clamp((value - t) / safe(t) * 2);
                yield new Point(offOrBehind(severity), severity);
            }
            case EQUAL -> {
                double gap = Math.abs(value - t) / safe(t);
                if (gap <= ABOUT) {
                    yield new Point(open ? GoalStatus.ON_TRACK : GoalStatus.DONE, 0);
                }
                if (open && value < t) {
                    yield new Point(GoalStatus.TO_GO, 0);
                }
                double severity = clamp(gap * 4);
                yield new Point(offOrBehind(severity), severity);
            }
            case BETWEEN -> {
                double high = spec.targetHigh() == null ? t : spec.targetHigh();
                if (value >= t && value <= high) {
                    yield new Point(open ? GoalStatus.ON_TRACK : GoalStatus.DONE, 0);
                }
                if (open && value < t) {
                    yield new Point(GoalStatus.TO_GO, 0);
                }
                double gap = value < t ? t - value : value - high;
                double severity = clamp(gap / safe(Math.max(high - t, t * 0.1)));
                yield new Point(offOrBehind(severity), severity);
            }
        };
    }

    private static double fill(Spec spec, double value) {
        double top = spec.comparator() == TargetComparator.BETWEEN && spec.targetHigh() != null
                ? spec.targetHigh()
                : spec.target();
        return top <= 0 ? (value <= 0 ? 0 : 1) : clamp(value / top);
    }

    private static Judgement none(LocalDate from, LocalDate to) {
        return new Judgement(null, GoalStatus.NO_DATA, 0, 0, from, to, null, null, null);
    }

    private static GoalStatus offOrBehind(double severity) {
        return severity >= OFF_TRACK_FROM ? GoalStatus.OFF_TRACK : GoalStatus.BEHIND;
    }

    static LocalDate weekOf(LocalDate date, DayOfWeek weekStart) {
        return date.with(TemporalAdjusters.previousOrSame(weekStart));
    }

    private static double safe(double v) {
        return Math.abs(v) < 1e-9 ? 1 : Math.abs(v);
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
