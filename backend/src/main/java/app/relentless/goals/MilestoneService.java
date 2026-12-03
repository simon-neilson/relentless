package app.relentless.goals;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.context.targets.StatsTargets;
import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.context.targets.TargetService;
import app.relentless.context.targets.TargetStatus;
import app.relentless.context.targets.TargetsApi;
import app.relentless.goals.GoalsApi.MilestoneInput;
import app.relentless.goals.GoalsApi.MilestonePace;
import app.relentless.goals.GoalsApi.MilestonePlan;
import app.relentless.goals.GoalsApi.MilestonePlanRequest;
import app.relentless.goals.GoalsApi.SaveMilestonesRequest;
import app.relentless.settings.SettingsService;
import app.relentless.stats.Snapshot;
import app.relentless.stats.SnapshotLoader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Milestones on the way to a long goal (FR-GOAL-18, FR-GOAL-23): plans worked out by code, with no
 * AI, and the milestones a person confirms saved as a version of the goal.
 */
@Service
public class MilestoneService {

    /** How far back the figure is read, for the person's own rate and today's figure. */
    private static final int LOOKBACK_DAYS = 70;

    /** A plan starts from a real reading no older than this. */
    private static final int RECENT_DAYS = 14;

    /** The weeks over which the person's own rate is worked out, for an ongoing goal's paces. */
    private static final int RATE_WEEKS = 8;

    private final TargetService targets;
    private final GoalsService goals;
    private final MilestoneStore store;
    private final SnapshotLoader loader;
    private final SettingsService settings;
    private final RowLevelSecurity rowLevelSecurity;
    private final JsonMapper json;

    MilestoneService(
            TargetService targets,
            GoalsService goals,
            MilestoneStore store,
            SnapshotLoader loader,
            SettingsService settings,
            RowLevelSecurity rowLevelSecurity,
            JsonMapper json) {
        this.targets = targets;
        this.goals = goals;
        this.store = store;
        this.loader = loader;
        this.settings = settings;
        this.rowLevelSecurity = rowLevelSecurity;
        this.json = json;
    }

    /** A plan for a goal or a draft, not saved (FR-GOAL-18). */
    @Transactional(readOnly = true)
    public MilestonePlan plan(UUID userId, MilestonePlanRequest request) {
        rowLevelSecurity.bindUser(userId);
        TargetsApi.Target goal = request.goalId() == null ? draft(request) : targets.get(userId, request.goalId());
        Snapshot snapshot = loader.load(userId);
        int every = everyWeeks(userId, request.everyWeeks());
        LocalDate due =
                request.due() != null ? request.due() : goal.cadence() == TargetCadence.BY_DATE ? goal.validTo() : null;
        return plan(userId, goal, snapshot, due, every);
    }

    /** Saves a goal's milestones, replacing those it had, as a new version of the goal. */
    @Transactional
    public GoalsApi.GoalsResponse save(UUID userId, UUID goalId, SaveMilestonesRequest request) {
        rowLevelSecurity.bindUser(userId);
        TargetsApi.Target goal = targets.get(userId, goalId);
        if (goal.status() != TargetStatus.CONFIRMED) {
            throw Problems.badRequest("Only an active goal can have milestones.");
        }
        Snapshot snapshot = loader.load(userId);
        LocalDate today = snapshot.today();
        LocalDate due =
                request.due() != null ? request.due() : goal.cadence() == TargetCadence.BY_DATE ? goal.validTo() : null;
        if (due == null) {
            throw Problems.badRequest("An ongoing goal needs a date to be broken into milestones.");
        }
        int max = settings.value(userId, "goals.maxMilestones").asInt();
        if (request.milestones().size() > max - 1) {
            throw Problems.badRequest("A goal can have at most " + max + " milestones, counting itself.");
        }
        if (request.milestones().isEmpty()) {
            throw Problems.badRequest("Give at least one milestone, or remove them all.");
        }
        Now now = now(userId, goal, snapshot);
        if (now.problem() != null) {
            throw Problems.badRequest(now.problem());
        }
        double target = GoalsService.target(goal);
        List<Milestones.Point> wanted = request.milestones().stream()
                .map(m -> new Milestones.Point(m.value().doubleValue(), m.due()))
                .toList();
        String problem = Milestones.problem(wanted, now.value(), target, due, today);
        if (problem != null) {
            throw Problems.badRequest(problem);
        }

        // A milestone kept as it was keeps the day it was planned; a new or changed one is planned
        // today, and can only be reached from today on (FR-GOAL-19).
        MilestoneStore.Stored before = store.get(userId, goalId);
        Map<String, LocalDate> planned = new LinkedHashMap<>();
        if (before != null) {
            before.milestones().forEach(m -> planned.put(key(m.value(), m.due()), m.plannedOn()));
        }
        List<Milestones.Saved> saved = new ArrayList<>();
        for (Milestones.Point m : wanted) {
            saved.add(new Milestones.Saved(m.value(), m.due(), planned.getOrDefault(key(m.value(), m.due()), today)));
        }
        Milestones.Point start = new Milestones.Point(now.value(), today);
        store.put(userId, goalId, start, saved);
        LocalDate newDue = goal.cadence() == TargetCadence.BY_DATE && due.equals(goal.validTo()) ? null : due;
        targets.recordMilestonesBound(userId, goalId, newDue, snapshot(start, saved));
        return goals.progressBound(userId, today);
    }

    /** Removes a goal's milestones: it's judged on its whole line again (FR-GOAL-23). */
    @Transactional
    public void clear(UUID userId, UUID goalId) {
        rowLevelSecurity.bindUser(userId);
        targets.get(userId, goalId);
        if (store.get(userId, goalId) == null) {
            return;
        }
        store.clear(userId, goalId);
        targets.recordMilestonesBound(userId, goalId, null, null);
    }

    private MilestonePlan plan(UUID userId, TargetsApi.Target goal, Snapshot snapshot, LocalDate due, int every) {
        LocalDate today = snapshot.today();
        String unit = goal.unit();
        Now now = now(userId, goal, snapshot);
        if (now.problem() != null) {
            return refused(today, due, every, unit, now.value(), now.problem());
        }
        double target = GoalsService.target(goal);
        if (Milestones.past(now.value(), target, target < now.value()) || Math.abs(now.value() - target) < 1e-9) {
            return refused(today, due, every, unit, now.value(), "It's already at the target.");
        }
        int minWeeks = settings.value(userId, "goals.milestoneMinWeeks").asInt();
        if (due == null) {
            Double rate = Milestones.ratePerWeek(now.values(), today, RATE_WEEKS);
            List<MilestonePace> paces = Milestones.paces(now.value(), target, rate, today, minWeeks).stream()
                    .map(p -> new MilestonePace(round(p.perWeek()), p.due(), p.own()))
                    .toList();
            return new MilestonePlan(round(now.value()), today, null, every, unit, List.of(), paces, null);
        }
        if (ChronoUnit.WEEKS.between(today, due) < minWeeks) {
            return refused(
                    today,
                    due,
                    every,
                    unit,
                    now.value(),
                    "Milestones are for goals at least " + minWeeks + " weeks away.");
        }
        int max = settings.value(userId, "goals.maxMilestones").asInt();
        Milestones.Plan plan = Milestones.plan(now.value(), today, target, due, every, max, step(unit, goal.metric()));
        List<MilestoneInput> milestones = plan.points().stream()
                .map(p -> new MilestoneInput(BigDecimal.valueOf(p.value()), p.due()))
                .toList();
        return new MilestonePlan(round(now.value()), today, due, every, unit, milestones, List.of(), null);
    }

    private static MilestonePlan refused(
            LocalDate today, LocalDate due, int every, String unit, Double start, String problem) {
        return new MilestonePlan(
                start == null ? null : round(start), today, due, every, unit, List.of(), List.of(), problem);
    }

    /** Today's figure: the latest, with a real reading in the last 2 weeks. */
    private record Now(Double value, java.util.NavigableMap<LocalDate, Double> values, String problem) {}

    private Now now(UUID userId, TargetsApi.Target goal, Snapshot snapshot) {
        LocalDate today = snapshot.today();
        if (TargetService.isHabit(goal.metric())) {
            return new Now(null, new java.util.TreeMap<>(), "A habit can't be broken into milestones.");
        }
        GoalsService.Figures figures = goals.figures(userId, goal, snapshot, today.minusDays(LOOKBACK_DAYS), today);
        if (!figures.measurable() || figures.additive()) {
            return new Now(
                    null, figures.values(), "Only a goal on a level, such as weight, can be broken into milestones.");
        }
        boolean recent = !figures.readings()
                .subSet(today.minusDays(RECENT_DAYS - 1), true, today, true)
                .isEmpty();
        Map.Entry<LocalDate, Double> latest = figures.values().floorEntry(today);
        if (!recent || latest == null) {
            return new Now(null, figures.values(), "It needs a reading in the last 2 weeks to plan from.");
        }
        return new Now(latest.getValue(), figures.values(), null);
    }

    /** A draft goal, as goal setup has it before it's saved (FR-GOAL-21). */
    private static TargetsApi.Target draft(MilestonePlanRequest r) {
        if (r.metric() == null || r.comparator() == null || r.target() == null) {
            throw Problems.badRequest("Give a goal, or a draft's metric, comparator and target.");
        }
        if (StatsTargets.statsMetric(r.metric()).isEmpty()) {
            throw Problems.badRequest("The app doesn't measure " + r.metric() + ".");
        }
        TargetCadence cadence = r.due() == null ? TargetCadence.ONGOING : TargetCadence.BY_DATE;
        return new TargetsApi.Target(
                null,
                null,
                "",
                "",
                "",
                r.metric(),
                r.comparator() == TargetComparator.BETWEEN ? TargetComparator.AT_LEAST : r.comparator(),
                r.target(),
                null,
                "",
                cadence,
                null,
                r.due(),
                "",
                TargetStatus.PROPOSED,
                null,
                1,
                false,
                "",
                null);
    }

    private int everyWeeks(UUID userId, Integer asked) {
        if (asked == null) {
            return settings.value(userId, "goals.milestoneWeeks").asInt();
        }
        if (asked < 2 || asked > 6) {
            throw Problems.badRequest("Milestones can be 2 to 6 weeks apart.");
        }
        return asked;
    }

    /** What milestones round to: whole beats a minute, a tenth of anything else. */
    static double step(String unit, String metric) {
        return "bpm".equalsIgnoreCase(unit) || metric.startsWith("heart") ? 1 : 0.1;
    }

    private static String key(double value, LocalDate due) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString() + "@" + due;
    }

    /** The plan and milestones as a version keeps them (FR-GOAL-02). */
    private String snapshot(Milestones.Point start, List<Milestones.Saved> milestones) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("start", Map.of("value", start.value(), "on", start.due().toString()));
        out.put(
                "milestones",
                milestones.stream()
                        .map(m -> Map.of("value", m.value(), "due", m.due().toString()))
                        .toList());
        return json.writeValueAsString(out);
    }

    private static double round(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
