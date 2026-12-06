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
import java.util.NavigableSet;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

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

    /**
     * An ongoing level outside its target is judged by which way it's heading: the last 7 days'
     * mean against the 7 days ending 2 weeks before. A change under this share of the figure is
     * holding steady, not heading anywhere.
     */
    static final double STEADY = 0.0025;

    /**
     * For an ongoing weight goal judged on the day's deficit, kcal a day the wrong way that counts
     * as fully off course: half of it is off track.
     */
    static final double AWAY_KCAL = 1000;

    private GoalMaths() {}

    /**
     * What a goal aims for.
     *
     * @param additive the figure adds up over days (food, steps, ticks) rather than being a level
     *     (weight, heart rate)
     * @param startedOn the day the goal started from: its first valid day, or the day it was added
     * @param due a by-date goal's due date
     * @param counted a day with no figure counts as 0, as an unticked habit day does
     * @param wholeOnArrival a day's figure is one whole reading, such as a night's sleep: a day
     *     with it is closed, even today (FR-GOAL-04)
     */
    record Spec(
            TargetComparator comparator,
            double target,
            Double targetHigh,
            TargetCadence cadence,
            boolean additive,
            LocalDate startedOn,
            LocalDate due,
            boolean counted,
            boolean wholeOnArrival) {

        Spec(
                TargetComparator comparator,
                double target,
                Double targetHigh,
                TargetCadence cadence,
                boolean additive,
                LocalDate startedOn,
                LocalDate due,
                boolean counted) {
            this(comparator, target, targetHigh, cadence, additive, startedOn, due, counted, false);
        }
    }

    /**
     * The day's figures and where they stand.
     *
     * @param values each day's figure; a missing day has no data
     * @param today the user's today: it and later days are still open
     * @param readings the days with a real reading behind them. A trend, such as weight's, has a
     *     figure every day between weigh-ins, but only these days were measured, so a level goal
     *     with none in its period has no data rather than the trend's guess.
     * @param monthStartDay the day the person's money month starts (FR-MON-10)
     * @param earlyRoom the share of what's left of a monthly limit allowed on top of the month's
     *     pace, for bills that fall early (FR-MON-11)
     * @param judgedTo the last day the figures are complete for, such as the last day every bank
     *     account is covered (FR-MON-09); null when every day up to today is. Days after it are
     *     never read as nothing.
     */
    record Days(
            NavigableMap<LocalDate, Double> values,
            LocalDate today,
            DayOfWeek weekStart,
            NavigableSet<LocalDate> readings,
            int monthStartDay,
            double earlyRoom,
            @Nullable LocalDate judgedTo) {

        /** Figures that are all readings, such as daily totals. */
        Days(NavigableMap<LocalDate, Double> values, LocalDate today, DayOfWeek weekStart) {
            this(values, today, weekStart, new TreeSet<>(values.keySet()));
        }

        /** Figures complete up to today, with months from the 1st and no early room. */
        Days(
                NavigableMap<LocalDate, Double> values,
                LocalDate today,
                DayOfWeek weekStart,
                NavigableSet<LocalDate> readings) {
            this(values, today, weekStart, readings, 1, 0, null);
        }

        /** Whether the figures stop short of the day: it's after the last day they're complete for. */
        boolean beyond(LocalDate date) {
            return judgedTo != null && date.isAfter(judgedTo);
        }

        boolean open(LocalDate date) {
            return !date.isBefore(today);
        }

        /** Whether there's a real reading from {@code from} to {@code to}, both included. */
        boolean readIn(LocalDate from, LocalDate to) {
            return !from.isAfter(to) && !readings.subSet(from, true, to, true).isEmpty();
        }
    }

    /**
     * The judgement, as {@link GoalsApi.GoalProgress} carries it.
     *
     * @param change an ongoing level's change over the last 2 weeks, signed; null otherwise
     * @param onDeficit judged on the day's deficit while weigh-ins are few (FR-GOAL-04, D75)
     */
    record Judgement(
            Double value,
            GoalStatus status,
            double severity,
            double progress,
            LocalDate from,
            LocalDate to,
            Double expected,
            Double start,
            Double neededPerWeek,
            Double change,
            boolean onDeficit) {

        Judgement(
                Double value,
                GoalStatus status,
                double severity,
                double progress,
                LocalDate from,
                LocalDate to,
                Double expected,
                Double start,
                Double neededPerWeek,
                Double change) {
            this(value, status, severity, progress, from, to, expected, start, neededPerWeek, change, false);
        }

        Judgement(
                Double value,
                GoalStatus status,
                double severity,
                double progress,
                LocalDate from,
                LocalDate to,
                Double expected,
                Double start,
                Double neededPerWeek) {
            this(value, status, severity, progress, from, to, expected, start, neededPerWeek, null, false);
        }
    }

    /** The goal on a day, with the 7 periods before it. */
    static Judgement judge(Spec spec, Days days, LocalDate date) {
        return switch (spec.cadence()) {
            case DAILY -> daily(spec, days, date);
            case WEEKLY -> {
                LocalDate from = weekOf(date, days.weekStart());
                yield period(spec, days, date, from, from.plusDays(6), 0);
            }
            case MONTHLY -> {
                LocalDate from = monthOf(date, days.monthStartDay());
                yield period(spec, days, date, from, from.plusMonths(1).minusDays(1), days.earlyRoom());
            }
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
                case MONTHLY ->
                    monthOf(date.minusMonths(i), days.monthStartDay())
                            .plusMonths(1)
                            .minusDays(1);
                case BY_DATE, ONGOING -> date.minusWeeks(i);
            };
            LocalDate periodStart = switch (spec.cadence()) {
                case WEEKLY -> at.minusDays(6);
                case MONTHLY -> monthOf(at, days.monthStartDay());
                default -> at;
            };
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
        if (days.beyond(date)) {
            return none(date, date);
        }
        Double value = days.values().get(date);
        // A whole reading, such as a night's sleep, is final once it's in: nothing more comes today.
        boolean open = days.open(date) && !(spec.wholeOnArrival() && value != null);
        if (value == null
                && (spec.counted() || (spec.additive() && (open || spec.comparator() == TargetComparator.AT_MOST)))) {
            // Nothing yet on an open day is 0 so far, and nothing at all under a limit keeps it. A
            // closed day with nothing logged otherwise reads as no data, never as zero (§5.5).
            value = 0.0;
        }
        if (value == null || (level(spec) && !days.readIn(date, date))) {
            return none(date, date);
        }
        Point point = point(spec, value, open);
        return new Judgement(value, point.status, point.severity, fill(spec, value), date, date, null, null, null);
    }

    /**
     * A week or money month on pace: an at-least target is on track while the figure keeps up with
     * the share of the period gone, an at-most one while it stays under that share, plus {@code
     * earlyRoom} of what's left of the limit. Figures that stop short of the day are judged at the
     * last day they're complete for (FR-MON-09), and a period with none of those days has no data.
     */
    private static Judgement period(
            Spec spec, Days days, LocalDate asked, LocalDate from, LocalDate to, double earlyRoom) {
        LocalDate date = asked;
        LocalDate judgedTo = days.judgedTo();
        if (judgedTo != null && date.isAfter(judgedTo)) {
            if (from.isAfter(judgedTo)) {
                return none(from, to);
            }
            date = judgedTo;
        }
        long length = ChronoUnit.DAYS.between(from, to) + 1;
        boolean open = days.open(date) || date.isBefore(to);
        Map<LocalDate, Double> week = days.values().subMap(from, true, date, true);
        if (!spec.additive()) {
            if (week.isEmpty() || !days.readIn(from, date)) {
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
        long elapsed = ChronoUnit.DAYS.between(from, date) + 1;
        double share = Math.min(1, (days.open(date) ? elapsed - 0.5 : elapsed) / (double) length);
        double expected = t * share;
        if (spec.comparator() == TargetComparator.EQUAL || spec.comparator() == TargetComparator.BETWEEN) {
            // Judged on the total at the end, but still a total with a pace, so Today's line says
            // what's left this week rather than a daily average (FR-GOAL-13).
            Point point = point(spec, value, open);
            return new Judgement(
                    value, point.status, point.severity, fill(spec, value), from, to, expected, null, null);
        }
        if (spec.comparator() == TargetComparator.AT_MOST) {
            expected += earlyRoom * (t - expected);
        }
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
        return line(spec, days, date, startDay, startEntry.getValue());
    }

    /**
     * A by-date goal judged against a straight line from {@code lineStart} on {@code lineFrom} to
     * the target on the due date. A goal's own line starts from its starting point; a stretch
     * between milestones starts from the milestone before (FR-GOAL-19). It isn't judged behind
     * until a week after the goal itself started.
     */
    static Judgement line(Spec spec, Days days, LocalDate date, LocalDate lineFrom, double lineStart) {
        LocalDate due = spec.due();
        Map.Entry<LocalDate, Double> nowEntry = days.values().floorEntry(date);
        if (nowEntry == null) {
            return none(lineFrom, due);
        }
        if (level(spec) && !days.readIn(date.minusDays(6), date)) {
            // No weigh-in in the last 7 days: the trend is only a guess, so it isn't judged.
            return none(lineFrom, due);
        }
        double start = lineStart;
        double now = nowEntry.getValue();
        double t = spec.target();
        boolean down = t < start;
        double journey = Math.abs(start - t);
        double progress = journey == 0 ? 1 : clamp((down ? start - now : now - start) / journey);
        long total = Math.max(1, ChronoUnit.DAYS.between(lineFrom, due));
        long gone = Math.max(0, ChronoUnit.DAYS.between(lineFrom, date));
        double expected = start + (t - start) * Math.min(1, (double) gone / total);
        long left = ChronoUnit.DAYS.between(date, due);
        Double needed = left > 0 ? (t - now) / (left / 7.0) : null;
        boolean reached = down ? now <= t : now >= t;
        if (reached) {
            return new Judgement(now, GoalStatus.DONE, 0, 1, lineFrom, due, expected, start, needed);
        }
        if (date.isAfter(due)) {
            return new Judgement(now, GoalStatus.OFF_TRACK, 1, progress, lineFrom, due, t, start, null);
        }
        boolean ahead = down ? now <= expected + 1e-9 : now >= expected - 1e-9;
        if (ahead) {
            return new Judgement(now, GoalStatus.ON_TRACK, 0, progress, lineFrom, due, expected, start, needed);
        }
        if (ChronoUnit.DAYS.between(spec.startedOn(), date) < SETTLING_DAYS) {
            return new Judgement(now, GoalStatus.TOO_EARLY, 0, progress, lineFrom, due, expected, start, needed);
        }
        double severity = journey == 0 ? 1 : clamp(Math.abs(now - expected) / journey * 4);
        return new Judgement(now, offOrBehind(severity), severity, progress, lineFrom, due, expected, start, needed);
    }

    private static Judgement ongoing(Spec spec, Days days, LocalDate date) {
        LocalDate from = date.minusDays(6);
        if (level(spec) && !days.readIn(from, date)) {
            return none(from, date);
        }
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
        if (point.status == GoalStatus.DONE || spec.additive()) {
            return new Judgement(mean, status, point.severity, fill(spec, mean), from, date, null, null, null);
        }
        // A level outside its target, such as weight still above it. With no date there's no pace
        // to keep, so it's judged by which way it's heading: on track while it moves toward the
        // target, behind while it holds steady, and off track when it moves away.
        double severity = point.severity;
        Double change = null;
        Double earlier = mean(days.values().subMap(date.minusDays(20), true, date.minusDays(14), true));
        if (earlier == null || !days.readIn(date.minusDays(27), date.minusDays(7))) {
            // One weigh-in can't say which way it's heading.
            status = GoalStatus.TOO_EARLY;
            severity = 0;
        } else {
            change = mean - earlier;
            double toward = mean < aim(spec, mean) ? change : -change;
            double steady = STEADY * safe(mean);
            if (toward > steady) {
                status = GoalStatus.ON_TRACK;
                severity = 0;
            } else if (toward < -steady) {
                status = offOrBehind(severity);
            } else {
                status = GoalStatus.BEHIND;
                severity = Math.min(severity, OFF_TRACK_FROM - 0.01);
            }
        }
        if (spec.startedOn() == null) {
            return new Judgement(mean, status, severity, fill(spec, mean), from, date, null, null, null, change);
        }
        // The bar shows how much of the way from where it started has been covered, not the figure
        // over the target, which looks full.
        Map.Entry<LocalDate, Double> startEntry = days.values().ceilingEntry(spec.startedOn());
        if (startEntry == null || startEntry.getKey().isAfter(date)) {
            return new Judgement(mean, status, severity, 0, from, date, null, null, null, change);
        }
        double start = startEntry.getValue();
        double t = aim(spec, start);
        double journey = Math.abs(start - t);
        boolean down = t < start;
        double progress = journey == 0 ? 0 : clamp((down ? start - mean : mean - start) / journey);
        return new Judgement(mean, status, severity, progress, from, date, null, start, null, change);
    }

    /** A level, such as weight or resting heart rate, rather than a figure that adds up or a tick. */
    static boolean level(Spec spec) {
        return !spec.additive() && !spec.counted();
    }

    /** The edge of the target a figure outside it is heading for. */
    private static double aim(Spec spec, double value) {
        if (spec.comparator() == TargetComparator.BETWEEN && spec.targetHigh() != null && value > spec.targetHigh()) {
            return spec.targetHigh();
        }
        return spec.target();
    }

    private static Double mean(Map<LocalDate, Double> values) {
        return values.isEmpty()
                ? null
                : values.values().stream()
                        .mapToDouble(Double::doubleValue)
                        .average()
                        .orElse(0);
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

    /**
     * What judges a weight goal while weigh-ins are few (FR-GOAL-04, D75): each day's deficit on
     * course, positive for a deficit, and its rules.
     *
     * @param deficits each day's deficit on course (FR-TRD-07); a day with no food logged has none
     * @param kcalPerKg the energy in a kg of body weight ({@code bmr.kcalPerKg})
     * @param steadyKcal for an ongoing goal, the kcal a day either side of zero that's holding steady
     */
    record OnDeficit(NavigableMap<LocalDate, Double> deficits, double kcalPerKg, double steadyKcal) {}

    /**
     * A weight goal the weigh-ins can't judge yet (Too early) judged on the day's deficit instead
     * (FR-GOAL-04, D75). A by-date goal is on track when the deficit, kept up every day to the due
     * date, reaches the target; an ongoing one while the deficit moves the weight toward it. Any
     * other judgement, and a day with no deficit, is left as it was: nothing is assumed.
     *
     * @return the judgement on the deficit, marked by {@link Judgement#onDeficit()}; or {@code j}
     */
    static Judgement onDeficit(Spec spec, Judgement j, LocalDate date, OnDeficit rule) {
        if (rule == null || j.status() != GoalStatus.TOO_EARLY || j.value() == null || !level(spec)) {
            return j;
        }
        Double deficit = rule.deficits().get(date);
        if (deficit == null) {
            return j;
        }
        double now = j.value();
        double aim = aim(spec, now);
        // Positive when the day moves the weight toward the target: a deficit for a goal to lose,
        // a surplus for one to gain.
        double toward = aim < now ? deficit : -deficit;
        GoalStatus status;
        double severity;
        if (spec.cadence() == TargetCadence.BY_DATE && spec.due() != null) {
            long left = ChronoUnit.DAYS.between(date, spec.due());
            if (left <= 0) {
                return j;
            }
            double needed = Math.abs(now - aim) * rule.kcalPerKg() / left;
            if (toward + 1e-9 >= needed) {
                status = GoalStatus.ON_TRACK;
                severity = 0;
            } else {
                severity = needed <= 0 ? 0 : clamp((needed - toward) / needed);
                status = offOrBehind(severity);
            }
        } else {
            if (toward > rule.steadyKcal()) {
                status = GoalStatus.ON_TRACK;
                severity = 0;
            } else if (toward < -rule.steadyKcal()) {
                // Away from the target: behind, then off track from a day 500 kcal the wrong way.
                severity = clamp(-toward / AWAY_KCAL);
                status = offOrBehind(severity);
            } else {
                status = GoalStatus.BEHIND;
                severity = 0.25;
            }
        }
        return new Judgement(
                j.value(),
                status,
                severity,
                j.progress(),
                j.from(),
                j.to(),
                j.expected(),
                j.start(),
                j.neededPerWeek(),
                j.change(),
                true);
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

    /** The first day of the money month the day is in, for a month starting on {@code startDay}. */
    static LocalDate monthOf(LocalDate date, int startDay) {
        LocalDate start = date.withDayOfMonth(Math.min(startDay, date.lengthOfMonth()));
        if (start.isAfter(date)) {
            LocalDate before = date.minusMonths(1);
            start = before.withDayOfMonth(Math.min(startDay, before.lengthOfMonth()));
        }
        return start;
    }

    private static double safe(double v) {
        return Math.abs(v) < 1e-9 ? 1 : Math.abs(v);
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
