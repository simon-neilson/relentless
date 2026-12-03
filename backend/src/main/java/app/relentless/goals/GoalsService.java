package app.relentless.goals;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.context.targets.StatsTargets;
import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.context.targets.TargetService;
import app.relentless.context.targets.TargetService.Goal;
import app.relentless.context.targets.TargetsApi;
import app.relentless.goals.GoalsApi.GoalKind;
import app.relentless.goals.GoalsApi.GoalProgress;
import app.relentless.goals.GoalsApi.GoalsResponse;
import app.relentless.stats.MetricSeries;
import app.relentless.stats.Metrics;
import app.relentless.stats.Snapshot;
import app.relentless.stats.SnapshotLoader;
import app.relentless.stats.source.DailyValue;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Goals and how each is going (SPEC §4.18): the user's confirmed targets, in their order, each
 * judged by {@link GoalMaths} from the same figures the stats service gives Today and Trends.
 */
@Service
public class GoalsService {

    /** How far back figures are read for a goal's history: 8 weeks. */
    private static final int LOOKBACK_DAYS = 56;

    /** What Today's Macros card shows against a daily goal (FR-GOAL-05): protein. */
    private static final Set<String> MACROS = Set.of("intake.protein");

    private final TargetService targets;
    private final SnapshotLoader loader;
    private final Metrics metrics;
    private final HabitTicks ticks;
    private final RowLevelSecurity rowLevelSecurity;

    GoalsService(
            TargetService targets,
            SnapshotLoader loader,
            Metrics metrics,
            HabitTicks ticks,
            RowLevelSecurity rowLevelSecurity) {
        this.targets = targets;
        this.loader = loader;
        this.metrics = metrics;
        this.ticks = ticks;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    /** Every goal that applies on the date, in the user's order, with how it's going that day. */
    @Transactional(readOnly = true)
    public GoalsResponse progress(UUID userId, LocalDate date) {
        rowLevelSecurity.bindUser(userId);
        return progressBound(userId, date);
    }

    /** As {@link #progress}, for callers already inside a transaction bound to the user. */
    public GoalsResponse progressBound(UUID userId, LocalDate date) {
        List<Goal> goals = targets.goalsBound(userId, date);
        if (goals.isEmpty()) {
            return new GoalsResponse(date, List.of(), TodayLines.of(List.of()));
        }
        Snapshot snapshot = loader.load(userId);
        List<GoalProgress> found = new ArrayList<>();
        for (Goal goal : goals) {
            found.add(judge(userId, goal, snapshot, date));
        }
        return new GoalsResponse(date, found, TodayLines.of(found));
    }

    /** Sets the goals' order and whether each shows on Today (FR-GOAL-06). */
    public void place(UUID userId, GoalsApi.PlaceGoalsRequest request) {
        targets.place(
                userId,
                request.goals().stream()
                        .map(p -> new TargetService.Place(p.id(), p.showOnToday()))
                        .toList());
    }

    /** Ticks a habit goal for a day, or unticks it (FR-GOAL-07). */
    @Transactional
    public void tick(UUID userId, UUID goalId, LocalDate date, boolean done) {
        rowLevelSecurity.bindUser(userId);
        targets.requireHabitBound(userId, goalId);
        LocalDate today = loader.load(userId).today();
        if (date.isAfter(today)) {
            throw Problems.badRequest("A habit can't be ticked for a day that hasn't come yet.");
        }
        if (done) {
            ticks.tick(userId, goalId, date);
        } else {
            ticks.untick(userId, goalId, date);
        }
    }

    private GoalProgress judge(UUID userId, Goal goal, Snapshot snapshot, LocalDate date) {
        TargetsApi.Target t = goal.target();
        boolean habit = TargetService.isHabit(t.metric());
        LocalDate startedOn = t.validFrom() != null
                ? t.validFrom()
                : goal.createdAt().atZone(snapshot.zone()).toLocalDate();
        LocalDate from = startedOn.isBefore(date.minusDays(LOOKBACK_DAYS)) ? startedOn : date.minusDays(LOOKBACK_DAYS);
        if (from.isBefore(date.minusDays(3660))) {
            from = date.minusDays(3660);
        }

        TreeMap<LocalDate, Double> values = new TreeMap<>();
        TreeSet<LocalDate> readings = new TreeSet<>();
        boolean additive = true;
        String metric = null;
        boolean measurable = true;
        boolean paused = false;
        if (habit) {
            for (LocalDate day : ticks.between(userId, t.id(), from, date)) {
                values.put(day, 1.0);
                readings.add(day);
            }
        } else {
            Optional<String> mapped = StatsTargets.statsMetric(t.metric());
            paused = mapped.flatMap(m -> snapshot.sessions().metric(m))
                    .map(m -> m.category().archived()
                            || (m.type() != null && m.type().archived()))
                    .orElse(false);
            if (paused) {
                metric = mapped.get();
                measurable = false;
            } else if (mapped.isPresent() && Metrics.isKnown(mapped.get(), snapshot)) {
                metric = mapped.get();
                boolean flip = StatsTargets.isDeficit(t.metric());
                MetricSeries series = metrics.series(metric, snapshot, from, date);
                additive = series.additive();
                measurable = series.available();
                for (DailyValue v : series.values()) {
                    values.put(v.date(), flip ? -v.value() : v.value());
                }
                // A trend's days of real readings, such as weigh-ins; every day with a figure otherwise.
                readings.addAll(Metrics.isTrend(metric) ? series.dayWeights().keySet() : values.keySet());
            } else {
                measurable = false;
            }
        }

        double target = Math.abs(t.value().doubleValue());
        if (!StatsTargets.isDeficit(t.metric())) {
            target = t.value().doubleValue();
        }
        GoalMaths.Spec spec = new GoalMaths.Spec(
                t.comparator(),
                target,
                t.valueHigh() == null ? null : t.valueHigh().doubleValue(),
                t.cadence(),
                additive,
                startedOn,
                t.cadence() == TargetCadence.BY_DATE ? t.validTo() : null,
                habit);
        GoalMaths.Days days = new GoalMaths.Days(values, snapshot.today(), snapshot.weekStart(), readings);
        GoalMaths.Judgement j = measurable
                ? GoalMaths.judge(spec, days, date)
                : new GoalMaths.Judgement(
                        null,
                        paused ? GoalsApi.GoalStatus.PAUSED : GoalsApi.GoalStatus.NO_DATA,
                        0,
                        0,
                        date,
                        date,
                        null,
                        null,
                        null);
        List<GoalsApi.GoalStatus> history = measurable ? GoalMaths.history(spec, days, date) : List.of();

        return new GoalProgress(
                t.id(),
                t.sectionId(),
                t.name(),
                habit ? GoalKind.HABIT : GoalKind.MEASURED,
                metric,
                t.comparator(),
                t.value(),
                t.valueHigh(),
                t.unit(),
                t.cadence(),
                goal.showOnToday(),
                coveredBy(t, metric),
                round(j.value()),
                j.status(),
                round2(j.severity()),
                round2(j.progress()),
                j.from(),
                j.to(),
                round(j.expected()),
                round(j.start()),
                j.start() != null ? startedOn : null,
                t.cadence() == TargetCadence.BY_DATE ? t.validTo() : null,
                round(j.neededPerWeek()),
                round(j.change()),
                habit ? values.containsKey(date) : null,
                habit ? GoalMaths.streak(days, date) : 0,
                history,
                t.summary());
    }

    /**
     * The standard card that already shows a daily goal: a calorie deficit or limit in Calories
     * left, protein in Macros (FR-GOAL-05).
     */
    static String coveredBy(TargetsApi.Target t, String metric) {
        if (metric == null || t.cadence() != TargetCadence.DAILY) {
            return null;
        }
        if (StatsTargets.isDeficit(t.metric())
                || (metric.equals("intake.kcal") && t.comparator() == TargetComparator.AT_MOST)) {
            return "budget";
        }
        return MACROS.contains(metric) ? "macros" : null;
    }

    private static Double round(Double v) {
        return v == null ? null : Math.round(v * 10.0) / 10.0;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
