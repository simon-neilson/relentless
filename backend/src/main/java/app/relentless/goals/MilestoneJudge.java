package app.relentless.goals;

import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.context.targets.TargetsApi;
import app.relentless.goals.GoalsApi.GoalMilestone;
import app.relentless.goals.GoalsApi.GoalMilestones;
import app.relentless.goals.GoalsApi.GoalStatus;
import app.relentless.goals.GoalsApi.MilestoneState;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A goal with milestones, judged by the next one (FR-GOAL-19). Pure. */
final class MilestoneJudge {

    private MilestoneJudge() {}

    /** What the milestones change about a goal's progress. */
    record Result(GoalMilestones milestones, GoalStatus status, double severity, Double expected) {}

    /**
     * Judges a by-date level goal with a plan: its milestones' standings, and the goal's status on
     * the stretch of its line to the next milestone.
     *
     * @param whole the goal judged on its own line, which stands when the stretch can't be judged
     */
    static Result judge(
            MilestoneStore.Stored plan,
            GoalMaths.Spec spec,
            GoalMaths.Days days,
            LocalDate date,
            double target,
            LocalDate due,
            GoalMaths.Judgement whole) {
        boolean down = target < plan.start().value();
        List<Milestones.Standing> standings = Milestones.standings(
                plan.milestones(),
                new Milestones.Point(target, due),
                plan.start().due(),
                down,
                days.values(),
                days.readings(),
                date);
        List<GoalMilestone> items = new ArrayList<>();
        int reached = 0;
        Integer next = null;
        for (int i = 0; i < standings.size(); i++) {
            Milestones.Standing s = standings.get(i);
            if (s.state() == MilestoneState.REACHED) {
                reached++;
            }
            if (s.state() == MilestoneState.NEXT) {
                next = i + 1;
            }
            items.add(new GoalMilestone(
                    i + 1,
                    round(s.point().value()),
                    s.point().due(),
                    s.state(),
                    s.reachedOn(),
                    s.daysEarly(),
                    s.last()));
        }

        GoalStatus status = whole.status();
        double severity = whole.severity();
        Double expected = whole.expected();
        double nextProgress = 0;
        Double nextNeeded = null;
        Double toGo = null;
        Milestones.Point[] stretch = Milestones.stretch(plan.start(), standings);
        if (stretch != null) {
            Milestones.Point before = stretch[0];
            Milestones.Point upcoming = stretch[1];
            GoalMaths.Spec leg = new GoalMaths.Spec(
                    down ? TargetComparator.AT_MOST : TargetComparator.AT_LEAST,
                    upcoming.value(),
                    null,
                    TargetCadence.BY_DATE,
                    spec.additive(),
                    spec.startedOn(),
                    upcoming.due(),
                    spec.counted());
            GoalMaths.Judgement j = GoalMaths.line(leg, days, date, before.due(), before.value());
            if (j.status() != GoalStatus.NO_DATA) {
                status = j.status() == GoalStatus.DONE ? GoalStatus.ON_TRACK : j.status();
                severity = j.severity();
                expected = j.expected();
                nextProgress = j.progress();
                nextNeeded = j.neededPerWeek();
            }
            Map.Entry<LocalDate, Double> now = days.values().floorEntry(date);
            if (now != null) {
                toGo = round(Math.abs(now.getValue() - upcoming.value()));
            }
        } else if (reached == standings.size()) {
            nextProgress = 1;
        }
        return new Result(
                new GoalMilestones(
                        standings.size(),
                        reached,
                        next,
                        Math.round(nextProgress * 100.0) / 100.0,
                        nextNeeded == null ? null : round(nextNeeded),
                        toGo,
                        round(plan.start().value()),
                        plan.start().due(),
                        items),
                status,
                severity,
                expected);
    }

    /**
     * Whether a goal on a level is long enough to break into milestones (FR-GOAL-18): by a date at
     * least {@code minWeeks} weeks away, or ongoing with its figure outside the target.
     */
    static boolean longEnough(
            TargetsApi.Target t, GoalMaths.Spec spec, GoalMaths.Judgement j, LocalDate date, int minWeeks) {
        return switch (t.cadence()) {
            case BY_DATE ->
                t.validTo() != null
                        && ChronoUnit.WEEKS.between(date, t.validTo()) >= minWeeks
                        && j.status() != GoalStatus.DONE;
            case ONGOING -> j.value() != null && !inside(spec, j.value());
            case DAILY, WEEKLY, MONTHLY -> false;
        };
    }

    /** Whether a level is inside its target. */
    static boolean inside(GoalMaths.Spec spec, double value) {
        double t = spec.target();
        return switch (spec.comparator()) {
            case AT_LEAST -> value >= t;
            case AT_MOST -> value <= t;
            case EQUAL -> Math.abs(value - t) <= GoalMaths.ABOUT * Math.max(Math.abs(t), 1e-9);
            case BETWEEN -> value >= t && value <= (spec.targetHigh() == null ? t : spec.targetHigh());
        };
    }

    private static double round(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
