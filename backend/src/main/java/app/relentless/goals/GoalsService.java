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
import app.relentless.metrics.MetricStateService;
import app.relentless.metrics.MetricStatesApi.MetricAvailability;
import app.relentless.metrics.MetricStatesApi.MetricStateView;
import app.relentless.money.MoneyService;
import app.relentless.settings.SettingsService;
import app.relentless.stats.CalorieBudgets;
import app.relentless.stats.InvalidWindowException;
import app.relentless.stats.MetricSeries;
import app.relentless.stats.Metrics;
import app.relentless.stats.ResolvedWindow;
import app.relentless.stats.Snapshot;
import app.relentless.stats.SnapshotLoader;
import app.relentless.stats.StatsApi.CalorieBudget;
import app.relentless.stats.Window;
import app.relentless.stats.source.DailyValue;
import app.relentless.stats.source.DayRecord;
import app.relentless.stats.source.DerivedTargets;
import app.relentless.stats.source.Target;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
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
    private final MilestoneStore milestoneStore;
    private final SettingsService settings;
    private final RowLevelSecurity rowLevelSecurity;
    private final MovingWith movingWith;
    private final ObjectProvider<TodayLayouts> layouts;
    private final GoalPauses pauses;
    private final MoneyService money;
    private final List<GoalParts> partSources;
    private final ObjectProvider<MetricStateService> metricStates;
    private final ObjectProvider<DerivedTargets> derivedTargets;

    GoalsService(
            TargetService targets,
            SnapshotLoader loader,
            Metrics metrics,
            HabitTicks ticks,
            MilestoneStore milestoneStore,
            SettingsService settings,
            RowLevelSecurity rowLevelSecurity,
            MovingWith movingWith,
            ObjectProvider<TodayLayouts> layouts,
            GoalPauses pauses,
            MoneyService money,
            List<GoalParts> partSources,
            ObjectProvider<MetricStateService> metricStates,
            ObjectProvider<DerivedTargets> derivedTargets) {
        this.targets = targets;
        this.loader = loader;
        this.metrics = metrics;
        this.ticks = ticks;
        this.milestoneStore = milestoneStore;
        this.settings = settings;
        this.rowLevelSecurity = rowLevelSecurity;
        this.movingWith = movingWith;
        this.layouts = layouts;
        this.pauses = pauses;
        this.money = money;
        this.partSources = List.copyOf(partSources);
        this.metricStates = metricStates;
        this.derivedTargets = derivedTargets;
    }

    /** Every goal that applies on the date, in the user's order, with how it's going that day. */
    @Transactional(readOnly = true)
    public GoalsResponse progress(UUID userId, LocalDate date) {
        rowLevelSecurity.bindUser(userId);
        return progressBound(userId, date);
    }

    /**
     * The ids of the goals that apply on the date, by name, in the user's order: what {@link
     * #progressBound} lists, without reading the history to work out how each is going.
     */
    public Map<String, UUID> idsByNameBound(UUID userId, LocalDate date) {
        Map<String, UUID> byName = new LinkedHashMap<>();
        targets.goalsBound(userId, date)
                .forEach(g -> byName.put(g.target().name(), g.target().id()));
        return byName;
    }

    /** As {@link #progress}, for callers already inside a transaction bound to the user. */
    public GoalsResponse progressBound(UUID userId, LocalDate date) {
        List<Goal> goals = targets.goalsBound(userId, date);
        if (goals.isEmpty()) {
            return new GoalsResponse(date, List.of(), TodayLines.of(List.of()));
        }
        Snapshot snapshot = loader.load(userId);
        Map<UUID, MilestoneStore.Stored> plans = milestoneStore.all(userId);
        int minWeeks = settings.value(userId, "goals.milestoneMinWeeks").asInt();
        Map<UUID, LocalDate> paused = pauses.all(userId);
        List<GoalProgress> found = new ArrayList<>();
        for (Goal goal : goals) {
            UUID id = goal.target().id();
            found.add(judge(userId, goal, snapshot, date, plans.get(id), minWeeks, paused.get(id)));
        }
        // Each goal's metric's source (FR-MET-07): waiting for data, paused by itself, or Late.
        Map<String, MetricStateView> sources = metricStates
                .getObject()
                .forGoals(
                        userId,
                        snapshot,
                        found.stream()
                                .map(GoalProgress::metric)
                                .filter(Objects::nonNull)
                                .toList());
        found.replaceAll(g -> g.metric() == null ? g : held(g, sources.get(g.metric()), date));
        return new GoalsResponse(date, found, TodayLines.of(found));
    }

    /**
     * How each goal that applied on the week's last day went over the week starting {@code
     * weekStart} (FR-COACH-11), in the user's order. For callers already bound to the user.
     */
    public List<GoalWeek> week(UUID userId, Snapshot snapshot, LocalDate weekStart) {
        LocalDate weekEnd = weekStart.plusDays(6);
        List<Goal> goals = targets.goalsBound(userId, weekEnd);
        if (goals.isEmpty()) {
            return List.of();
        }
        Map<UUID, MilestoneStore.Stored> plans = milestoneStore.all(userId);
        int minWeeks = settings.value(userId, "goals.milestoneMinWeeks").asInt();
        List<GoalWeek> found = new ArrayList<>();
        for (Goal goal : goals) {
            MilestoneStore.Stored plan = plans.get(goal.target().id());
            Prepared p = prepare(userId, goal, snapshot, weekEnd, plan);
            found.add(GoalWeeks.of(p, judge(p, weekEnd, plan, minWeeks), weekStart));
        }
        return found;
    }

    /**
     * Past goals (FR-GOAL-22): every retired goal, most recently retired first, as it stood on the
     * day it was retired, with its milestones.
     */
    @Transactional(readOnly = true)
    public GoalsApi.PastGoalsResponse past(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        List<Goal> retired = targets.retiredGoalsBound(userId);
        if (retired.isEmpty()) {
            return new GoalsApi.PastGoalsResponse(List.of());
        }
        Snapshot snapshot = loader.load(userId);
        Map<UUID, MilestoneStore.Stored> plans = milestoneStore.all(userId);
        int minWeeks = settings.value(userId, "goals.milestoneMinWeeks").asInt();
        List<GoalsApi.PastGoal> found = new ArrayList<>();
        for (Goal goal : retired) {
            LocalDate retiredOn = goal.target().updatedAt() == null
                    ? snapshot.today()
                    : snapshot.dayOf(goal.target().updatedAt());
            GoalProgress judged = judge(
                    userId, goal, snapshot, retiredOn, plans.get(goal.target().id()), minWeeks, null);
            found.add(new GoalsApi.PastGoal(judged, retiredOn, reachedOn(judged)));
        }
        return new GoalsApi.PastGoalsResponse(found);
    }

    /** The day a goal was reached, when its last milestone says so. */
    private static LocalDate reachedOn(GoalProgress goal) {
        if (goal.milestones() == null) {
            return null;
        }
        return goal.milestones().items().stream()
                .filter(GoalsApi.GoalMilestone::last)
                .map(GoalsApi.GoalMilestone::reachedOn)
                .filter(java.util.Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    /** A goal's page (FR-GOAL-16, FR-GOAL-17): how it stands on the day, and what's moving with it. */
    @Transactional(readOnly = true)
    public GoalsApi.GoalPage page(UUID userId, UUID goalId, LocalDate date) {
        rowLevelSecurity.bindUser(userId);
        List<GoalProgress> all = progressBound(userId, date).goals();
        GoalProgress goal = all.stream()
                .filter(g -> goalId.equals(g.id()))
                .findFirst()
                .orElseThrow(() -> Problems.notFound("No such goal on that day."));
        List<GoalsApi.MovingFigure> moving = movingWith.of(
                loader.load(userId), goal, all, layouts.getObject().foodInUse(userId));
        return new GoalsApi.GoalPage(date, goal, moving);
    }

    /**
     * A weekly goal's figure for each week of a window, for its chart (FR-GOAL-16): the goal as it
     * applies on {@code date}, judged week by week by its own rule.
     */
    @Transactional(readOnly = true)
    public GoalsApi.GoalChartWeeks chartWeeks(UUID userId, UUID goalId, LocalDate date, String window) {
        rowLevelSecurity.bindUser(userId);
        Goal goal = targets.goalsBound(userId, date).stream()
                .filter(g -> goalId.equals(g.target().id()))
                .findFirst()
                .orElseThrow(() -> Problems.notFound("No such goal on that day."));
        Snapshot snapshot = loader.load(userId);
        ResolvedWindow resolved;
        try {
            resolved = snapshot.resolve(Window.parse(window));
        } catch (InvalidWindowException e) {
            throw Problems.badRequest(e.getMessage());
        }
        LocalDate to = resolved.to().isAfter(snapshot.today()) ? snapshot.today() : resolved.to();
        LocalDate from = GoalMaths.weekOf(resolved.from(), snapshot.weekStart());
        Prepared p = prepare(userId, goal, snapshot, to, null, from);
        return new GoalsApi.GoalChartWeeks(GoalWeeks.chart(p, resolved.from(), to));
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

    /**
     * Ticks a habit goal on several past days at once, as a made-up demo history does (FR-ACC-12):
     * the checks {@link #tick} makes, once for them all. Days to come are left out.
     */
    @Transactional
    public void tickDays(UUID userId, UUID goalId, java.util.Collection<LocalDate> dates) {
        rowLevelSecurity.bindUser(userId);
        targets.requireHabitBound(userId, goalId);
        LocalDate today = loader.load(userId).today();
        dates.stream().filter(date -> !date.isAfter(today)).forEach(date -> ticks.tick(userId, goalId, date));
    }

    /**
     * A goal's figures: each day's value, and the days with a real reading behind them.
     *
     * @param metric the stats metric read; null for a habit or a goal the app can't measure
     * @param additive the figure adds up over days, rather than being a level such as weight
     * @param measurable there's a series to judge
     * @param paused it's on an archived session category or type (FR-GOAL-11)
     */
    record Figures(
            TreeMap<LocalDate, Double> values,
            TreeSet<LocalDate> readings,
            String metric,
            boolean additive,
            boolean measurable,
            boolean paused,
            @Nullable LocalDate judgedTo) {

        Figures(
                TreeMap<LocalDate, Double> values,
                TreeSet<LocalDate> readings,
                String metric,
                boolean additive,
                boolean measurable,
                boolean paused) {
            this(values, readings, metric, additive, measurable, paused, null);
        }
    }

    /** Reads a goal's figures from {@code from} to {@code date}. */
    Figures figures(UUID userId, TargetsApi.Target t, Snapshot snapshot, LocalDate from, LocalDate date) {
        TreeMap<LocalDate, Double> values = new TreeMap<>();
        TreeSet<LocalDate> readings = new TreeSet<>();
        if (TargetService.isHabit(t.metric())) {
            for (LocalDate day : ticks.between(userId, t.id(), from, date)) {
                values.put(day, 1.0);
                readings.add(day);
            }
            return new Figures(values, readings, null, true, true, false);
        }
        Optional<String> mapped = StatsTargets.statsMetric(t.metric());
        boolean paused = mapped.flatMap(m -> snapshot.sessions().metric(m))
                .map(m ->
                        m.category().archived() || (m.type() != null && m.type().archived()))
                .orElse(false);
        if (paused) {
            return new Figures(values, readings, mapped.get(), true, false, true);
        }
        if (mapped.isEmpty() || !Metrics.isKnown(mapped.get(), snapshot)) {
            return new Figures(values, readings, null, true, false, false);
        }
        return series(mapped.get(), StatsTargets.isDeficit(t.metric()), snapshot, from, date);
    }

    /** Reads a stats metric's figures from {@code from} to {@code date}, its sign flipped for a deficit. */
    private Figures series(String metric, boolean flip, Snapshot snapshot, LocalDate from, LocalDate date) {
        TreeMap<LocalDate, Double> values = new TreeMap<>();
        TreeSet<LocalDate> readings = new TreeSet<>();
        MetricSeries series = metrics.series(metric, snapshot, from, date);
        for (DailyValue v : series.values()) {
            values.put(v.date(), flip ? -v.value() : v.value());
        }
        // A trend's days of real readings, such as weigh-ins; every day with a figure otherwise.
        readings.addAll(Metrics.isTrend(metric) ? series.dayWeights().keySet() : values.keySet());
        // Money's figures stop at the last day every account is covered for (FR-MON-09): days
        // after it are unknown, and with none at all nothing in the window is.
        LocalDate judgedTo = null;
        if (metrics.stopsWhereComplete(metric)) {
            LocalDate last = values.isEmpty() ? from.minusDays(1) : values.lastKey();
            judgedTo = last.isBefore(date) ? last : null;
        }
        return new Figures(values, readings, metric, series.additive(), series.available(), false, judgedTo);
    }

    /** The day a goal started from: its first valid day, or the day it was added. */
    static LocalDate startedOn(Goal goal, Snapshot snapshot) {
        TargetsApi.Target t = goal.target();
        return t.validFrom() != null ? t.validFrom() : snapshot.dayOf(goal.createdAt());
    }

    /** The figure a goal aims for, with a deficit's sign put right. */
    static double target(TargetsApi.Target t) {
        return StatsTargets.isDeficit(t.metric())
                ? Math.abs(t.value().doubleValue())
                : t.value().doubleValue();
    }

    /**
     * A goal's figures read and its rule set up, ready to judge any day up to the date they were
     * read to.
     *
     * @param metric the stats metric it reads; null for a habit or a goal the app can't measure
     * @param measurable false when there's nothing to judge it on, or it's paused
     * @param pausedOn the day the person paused it, while it's paused (FR-GOAL-22); null otherwise
     * @param onDeficit for a weight goal, the days' deficits that judge it while weigh-ins are few
     *     (FR-GOAL-04, D75); null otherwise
     */
    record Prepared(
            Goal goal,
            TargetsApi.Target target,
            boolean habit,
            String metric,
            boolean measurable,
            boolean paused,
            LocalDate startedOn,
            GoalMaths.Spec spec,
            GoalMaths.Days days,
            List<PreparedPart> parts,
            LocalDate pausedOn,
            GoalMaths.@Nullable OnDeficit onDeficit) {

        Prepared(
                Goal goal,
                TargetsApi.Target target,
                boolean habit,
                String metric,
                boolean measurable,
                boolean paused,
                LocalDate startedOn,
                GoalMaths.Spec spec,
                GoalMaths.Days days) {
            this(goal, target, habit, metric, measurable, paused, startedOn, spec, days, List.of(), null, null);
        }
    }

    /** A part of a goal made of several, read and ready to judge by the goal's rule. */
    record PreparedPart(GoalParts.Part part, GoalMaths.Spec spec, GoalMaths.Days days) {}

    /** Reads a goal's figures from its start (or 8 weeks back) to {@code date} and sets up its rule. */
    Prepared prepare(UUID userId, Goal goal, Snapshot snapshot, LocalDate date, MilestoneStore.Stored plan) {
        return prepare(userId, goal, snapshot, date, plan, null);
    }

    /** As {@link #prepare}, reading back to {@code readFrom} too when it's earlier. */
    Prepared prepare(
            UUID userId,
            Goal goal,
            Snapshot snapshot,
            LocalDate date,
            MilestoneStore.@Nullable Stored plan,
            @Nullable LocalDate readFrom) {
        TargetsApi.Target t = goal.target();
        boolean habit = TargetService.isHabit(t.metric());
        LocalDate startedOn = startedOn(goal, snapshot);
        LocalDate from = readsFrom(t, startedOn, date, plan, readFrom);
        Figures figures = figures(userId, t, snapshot, from, date);
        GoalMaths.Spec spec = new GoalMaths.Spec(
                t.comparator(),
                target(t),
                t.valueHigh() == null ? null : t.valueHigh().doubleValue(),
                t.cadence(),
                figures.additive(),
                startedOn,
                t.cadence() == TargetCadence.BY_DATE ? t.validTo() : null,
                habit,
                figures.metric() != null && metrics.wholeOnArrival(figures.metric()));
        boolean monthly = t.cadence() == TargetCadence.MONTHLY;
        GoalMaths.Days days = new GoalMaths.Days(
                figures.values(),
                snapshot.today(),
                snapshot.weekStart(),
                figures.readings(),
                monthly ? money.monthStartDay(userId) : 1,
                monthly ? settings.value(userId, "money.earlyRoomShare").asDouble() : 0,
                figures.judgedTo());
        List<PreparedPart> parts = figures.metric() != null && figures.measurable()
                ? parts(userId, figures.metric(), spec, days, snapshot, from, date)
                : List.of();
        return new Prepared(
                goal,
                t,
                habit,
                figures.metric(),
                figures.measurable(),
                figures.paused(),
                startedOn,
                spec,
                days,
                List.copyOf(parts),
                null,
                "weight.trend".equals(figures.metric()) && GoalMaths.level(spec)
                        ? onDeficit(userId, snapshot, from, date)
                        : null);
    }

    /**
     * How far back a goal's figures are read: far enough for its history (8 weeks, or 8 money
     * months), its start, its milestone plan's start and {@code readFrom}, but no more than 10 years.
     */
    private static LocalDate readsFrom(
            TargetsApi.Target t,
            LocalDate startedOn,
            LocalDate date,
            MilestoneStore.@Nullable Stored plan,
            @Nullable LocalDate readFrom) {
        LocalDate back = t.cadence() == TargetCadence.MONTHLY
                ? date.minusMonths(GoalMaths.HISTORY + 1)
                : date.minusDays(LOOKBACK_DAYS);
        LocalDate from = startedOn.isBefore(back) ? startedOn : back;
        if (plan != null && plan.start().due().isBefore(from)) {
            from = plan.start().due();
        }
        if (readFrom != null && readFrom.isBefore(from)) {
            from = readFrom;
        }
        LocalDate earliest = date.minusDays(3660);
        return from.isBefore(earliest) ? earliest : from;
    }

    /** The parts a goal's metric is made of, each judged like the goal on its own figures. */
    private List<PreparedPart> parts(
            UUID userId,
            String metric,
            GoalMaths.Spec spec,
            GoalMaths.Days days,
            Snapshot snapshot,
            LocalDate from,
            LocalDate date) {
        List<PreparedPart> parts = new ArrayList<>();
        for (GoalParts source : partSources) {
            for (GoalParts.Part part : source.parts(userId, metric)) {
                Figures pf = series(part.metric(), false, snapshot, from, date);
                GoalMaths.Spec ps = new GoalMaths.Spec(
                        spec.comparator(),
                        part.target(),
                        null,
                        spec.cadence(),
                        pf.additive(),
                        spec.startedOn(),
                        spec.due(),
                        false,
                        metrics.wholeOnArrival(part.metric()));
                GoalMaths.Days pd = new GoalMaths.Days(
                        pf.values(),
                        days.today(),
                        days.weekStart(),
                        pf.readings(),
                        days.monthStartDay(),
                        days.earlyRoom(),
                        pf.judgedTo());
                parts.add(new PreparedPart(part, ps, pd));
            }
        }
        return parts;
    }

    /**
     * Each day's deficit on course, from {@code from} to {@code date}, for judging a weight goal
     * while weigh-ins are few (FR-GOAL-04, D75). A day with no food logged, or no budget, has none:
     * nothing is assumed for it. The targets in effect on {@code date} set every day's budget.
     */
    private GoalMaths.OnDeficit onDeficit(UUID userId, Snapshot snapshot, LocalDate from, LocalDate date) {
        DerivedTargets source = derivedTargets.getIfAvailable();
        List<Target> own = source == null ? List.of() : source.activeOn(userId, date);
        TreeMap<LocalDate, Double> deficits = new TreeMap<>();
        LocalDate first = from.isBefore(date.minusDays(LOOKBACK_DAYS)) ? date.minusDays(LOOKBACK_DAYS) : from;
        for (LocalDate d = first; !d.isAfter(date); d = d.plusDays(1)) {
            DayRecord record = snapshot.records().get(d);
            Double eaten = record == null || record.nutrition() == null
                    ? null
                    : record.nutrition().kcal();
            if (eaten == null || eaten <= 0) {
                continue;
            }
            var result = snapshot.timeline().on(d);
            Double burn = result == null ? null : result.out();
            boolean open = !d.isBefore(snapshot.today());
            CalorieBudget budget = CalorieBudgets.of(burn, eaten, own);
            if (budget != null) {
                deficits.put(d, CalorieBudgets.deficitOnCourse(budget, open));
            }
        }
        return new GoalMaths.OnDeficit(
                deficits,
                snapshot.params().bmrKcalPerKg(),
                settings.value(userId, "goals.steadyKcal").asDouble());
    }

    private GoalProgress judge(
            UUID userId,
            Goal goal,
            Snapshot snapshot,
            LocalDate date,
            MilestoneStore.Stored plan,
            int minWeeks,
            LocalDate pausedOn) {
        Prepared p = prepare(userId, goal, snapshot, date, plan);
        if (pausedOn != null) {
            // A paused goal isn't judged while paused (FR-GOAL-22).
            p = new Prepared(
                    p.goal(),
                    p.target(),
                    p.habit(),
                    p.metric(),
                    false,
                    true,
                    p.startedOn(),
                    p.spec(),
                    p.days(),
                    p.parts(),
                    pausedOn,
                    p.onDeficit());
        }
        return judge(p, date, plan, minWeeks);
    }

    /** The goal on {@code date}, from figures already read. */
    static GoalProgress judge(Prepared p, LocalDate date, MilestoneStore.Stored plan, int minWeeks) {
        TargetsApi.Target t = p.target();
        boolean habit = p.habit();
        LocalDate startedOn = p.startedOn();
        GoalMaths.Spec spec = p.spec();
        GoalMaths.Days days = p.days();
        double target = spec.target();
        boolean measurable = p.measurable();
        GoalMaths.Judgement j = measurable
                ? GoalMaths.onDeficit(spec, GoalMaths.judge(spec, days, date), date, p.onDeficit())
                : new GoalMaths.Judgement(
                        null,
                        p.paused() ? GoalsApi.GoalStatus.PAUSED : GoalsApi.GoalStatus.NO_DATA,
                        0,
                        0,
                        date,
                        date,
                        null,
                        null,
                        null);
        List<GoalsApi.GoalStatus> history = measurable ? GoalMaths.history(spec, days, date) : List.of();

        boolean level = measurable && !habit && GoalMaths.level(spec);
        GoalsApi.GoalMilestones milestones = null;
        GoalsApi.GoalStatus status = j.status();
        double severity = j.severity();
        Double expected = j.expected();
        if (plan != null && level && t.cadence() == TargetCadence.BY_DATE && t.validTo() != null) {
            MilestoneJudge.Result m = MilestoneJudge.judge(plan, spec, days, date, target, t.validTo(), j);
            milestones = m.milestones();
            status = m.status();
            severity = m.severity();
            expected = m.expected();
        }
        boolean canBreakDown = plan == null && level && MilestoneJudge.longEnough(t, spec, j, date, minWeeks);
        List<GoalsApi.GoalAction> actions = measurable && !habit ? actions(t, j, milestones, date) : List.of();

        return new GoalProgress(
                t.id(),
                t.sectionId(),
                t.name(),
                habit ? GoalKind.HABIT : GoalKind.MEASURED,
                p.metric(),
                t.comparator(),
                t.value(),
                t.valueHigh(),
                t.unit(),
                t.cadence(),
                p.goal().showOnToday(),
                coveredBy(t, p.metric()),
                round(j.value()),
                status,
                round2(severity),
                round2(j.progress()),
                j.from(),
                j.to(),
                round(expected),
                round(j.start()),
                j.start() != null ? startedOn : null,
                t.cadence() == TargetCadence.BY_DATE ? t.validTo() : null,
                round(j.neededPerWeek()),
                round(j.change()),
                habit ? days.values().containsKey(date) : null,
                habit ? GoalMaths.streak(days, date) : 0,
                history,
                t.summary(),
                milestones,
                canBreakDown,
                actions,
                measurable && days.beyond(date) && j.status() != GoalsApi.GoalStatus.NO_DATA ? days.judgedTo() : null,
                p.parts().stream()
                        .map(part -> {
                            GoalMaths.Judgement pj = GoalMaths.judge(part.spec(), part.days(), date);
                            return new GoalsApi.GoalPart(
                                    part.part().name(),
                                    part.part().metric(),
                                    part.part().target(),
                                    round(pj.value()),
                                    pj.status(),
                                    round2(pj.progress()),
                                    round(pj.expected()));
                        })
                        .toList(),
                p.pausedOn(),
                j.onDeficit() && status == j.status());
    }

    /**
     * The goal as its metric's source holds it on {@code date} (FR-MET-07). A metric that has never
     * had data and has no source waits for data: never judged, so never Behind. One that had data and
     * lost its source (gone quiet past {@code metrics.goneAfterDays}, switched off, not allowed or
     * ignored) is paused by itself from the day it went Late, and resumes by itself when data comes
     * back, as its state does. A Late one is judged as usual and carries the (!). A goal the person
     * paused stays as it is.
     */
    static GoalProgress held(GoalProgress g, MetricStateView view, LocalDate date) {
        if (view == null || g.pausedOn() != null || view.state() == MetricAvailability.COMING_IN) {
            return g;
        }
        if (view.state() == MetricAvailability.LATE) {
            return g.held(g.status(), g.actions(), new GoalsApi.GoalSource(GoalsApi.GoalSourceHold.LATE, view, null));
        }
        if (view.lastOn() == null) {
            return g.held(
                    GoalsApi.GoalStatus.NO_DATA,
                    List.of(),
                    new GoalsApi.GoalSource(GoalsApi.GoalSourceHold.WAITING_FOR_DATA, view, null));
        }
        LocalDate since = view.lateOn() != null ? view.lateOn() : view.lastOn().plusDays(1);
        if (date.isBefore(since)) {
            // A day before it stopped: judged on what came in then.
            return g;
        }
        return g.held(
                GoalsApi.GoalStatus.PAUSED,
                List.of(),
                new GoalsApi.GoalSource(GoalsApi.GoalSourceHold.PAUSED, view, since));
    }

    /**
     * What's waiting on the person's answer for a goal by a date (FR-GOAL-22): reached, its date
     * passed, or a milestone passed by.
     */
    static List<GoalsApi.GoalAction> actions(
            TargetsApi.Target t, GoalMaths.Judgement whole, GoalsApi.GoalMilestones milestones, LocalDate date) {
        if (t.cadence() != TargetCadence.BY_DATE || t.validTo() == null) {
            return List.of();
        }
        if (whole.status() == GoalsApi.GoalStatus.DONE) {
            return List.of(GoalsApi.GoalAction.KEEP, GoalsApi.GoalAction.RAISE, GoalsApi.GoalAction.RETIRE);
        }
        if (date.isAfter(t.validTo())) {
            return List.of(GoalsApi.GoalAction.MOVE_DATE, GoalsApi.GoalAction.KEEP_GOING, GoalsApi.GoalAction.RETIRE);
        }
        boolean passedBy = milestones != null
                && milestones.next() != null
                && milestones.items().stream().anyMatch(m -> m.state() == GoalsApi.MilestoneState.PASSED);
        return passedBy ? List.of(GoalsApi.GoalAction.REPLAN) : List.of();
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
