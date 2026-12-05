package app.relentless.goals;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.context.ContextApi;
import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetService;
import app.relentless.context.targets.TargetStatus;
import app.relentless.context.targets.TargetsApi;
import app.relentless.goals.GoalsApi.GoalLifecycleRequest;
import app.relentless.goals.GoalsApi.GoalMilestone;
import app.relentless.goals.GoalsApi.GoalProgress;
import app.relentless.goals.GoalsApi.MilestoneInput;
import app.relentless.goals.GoalsApi.MilestoneState;
import app.relentless.settings.SettingsService;
import app.relentless.stats.SnapshotLoader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A goal's turns in life, each answered by the person (FR-GOAL-22): keep, raise or retire a reached
 * goal; move the date of one whose date passed, or keep it going; re-plan after a milestone was
 * passed by; make a retired goal active again. Each is an ordinary change, a version of the goal.
 */
@Service
public class GoalLifecycle {

    private final TargetService targets;
    private final GoalsService goals;
    private final MilestoneService milestones;
    private final MilestoneStore store;
    private final SnapshotLoader loader;
    private final RowLevelSecurity rowLevelSecurity;
    private final GoalPauses pauses;
    private final SettingsService settings;

    GoalLifecycle(
            TargetService targets,
            GoalsService goals,
            MilestoneService milestones,
            MilestoneStore store,
            SnapshotLoader loader,
            RowLevelSecurity rowLevelSecurity,
            GoalPauses pauses,
            SettingsService settings) {
        this.targets = targets;
        this.goals = goals;
        this.milestones = milestones;
        this.store = store;
        this.loader = loader;
        this.rowLevelSecurity = rowLevelSecurity;
        this.pauses = pauses;
        this.settings = settings;
    }

    /** Does what the person picked, and returns the goals as they now stand. */
    @Transactional
    public GoalsApi.GoalsResponse answer(UUID userId, UUID goalId, GoalLifecycleRequest request) {
        rowLevelSecurity.bindUser(userId);
        TargetsApi.Target goal = targets.get(userId, goalId);
        LocalDate today = loader.load(userId).today();
        switch (request.action()) {
            case KEEP, KEEP_GOING -> keepGoing(userId, goal);
            case RETIRE -> status(userId, goal, TargetStatus.RETIRED);
            case REACTIVATE -> {
                if (goal.status() != TargetStatus.RETIRED) {
                    throw Problems.badRequest("Only a retired goal can be made active again.");
                }
                status(userId, goal, TargetStatus.CONFIRMED);
            }
            case RAISE -> raise(userId, goal, request, today);
            case MOVE_DATE -> moveDate(userId, goal, request.due(), today);
            case REPLAN -> replan(userId, goal, today);
            case PAUSE -> {
                active(goal);
                pauses.pause(userId, goal.id(), today);
            }
            case RESUME -> resume(userId, goal, Boolean.TRUE.equals(request.shift()), today);
        }
        return goals.progressBound(userId, today);
    }

    /** Holds the goal as an ongoing one at its target, with no date or milestones. */
    private void keepGoing(UUID userId, TargetsApi.Target goal) {
        active(goal);
        clearMilestones(userId, goal);
        TargetsApi.Target now = targets.get(userId, goal.id());
        targets.update(
                userId,
                goal.id(),
                new TargetsApi.UpdateTargetRequest(
                        now.version(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        TargetCadence.ONGOING,
                        new ContextApi.Validity(now.validFrom(), null),
                        null));
    }

    private void status(UUID userId, TargetsApi.Target goal, TargetStatus status) {
        targets.update(
                userId,
                goal.id(),
                new TargetsApi.UpdateTargetRequest(
                        goal.version(), null, null, null, null, null, null, null, null, status));
    }

    /** A new target, and a date for it; the milestones go, to be planned again from today. */
    private void raise(UUID userId, TargetsApi.Target goal, GoalLifecycleRequest request, LocalDate today) {
        active(goal);
        if (request.target() == null) {
            throw Problems.badRequest("Give the new target.");
        }
        LocalDate due = request.due() != null ? request.due() : goal.validTo();
        if (goal.cadence() == TargetCadence.BY_DATE && (due == null || !due.isAfter(today))) {
            throw Problems.badRequest("Give a date after today for the new target.");
        }
        clearMilestones(userId, goal);
        TargetsApi.Target now = targets.get(userId, goal.id());
        targets.update(
                userId,
                goal.id(),
                new TargetsApi.UpdateTargetRequest(
                        now.version(),
                        null,
                        null,
                        null,
                        request.target(),
                        null,
                        null,
                        due == null ? null : TargetCadence.BY_DATE,
                        due == null ? null : new ContextApi.Validity(now.validFrom(), due),
                        null));
    }

    /**
     * A new date. With milestones, a new plan from today's figure; those whose dates have passed
     * stay as they were (FR-GOAL-23).
     */
    private void moveDate(UUID userId, TargetsApi.Target goal, LocalDate due, LocalDate today) {
        active(goal);
        if (due == null || ChronoUnit.DAYS.between(today, due) < Milestones.MIN_GAP_DAYS * 2L) {
            throw Problems.badRequest("Give a new date at least 2 weeks away.");
        }
        if (store.get(userId, goal.id()) == null) {
            TargetsApi.Target now = targets.get(userId, goal.id());
            targets.update(
                    userId,
                    goal.id(),
                    new TargetsApi.UpdateTargetRequest(
                            now.version(),
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            TargetCadence.BY_DATE,
                            new ContextApi.Validity(now.validFrom(), due),
                            null));
            return;
        }
        if (!planAgain(userId, goal, due, today)) {
            // Too close for milestones: the date moves and the milestones go.
            clearMilestones(userId, goal);
            moveDate(userId, targets.get(userId, goal.id()), due, today);
        }
    }

    /**
     * A new plan to the goal's target by {@code due}, from today's figure; milestones whose dates
     * have passed stay as they were (FR-GOAL-23). False, with nothing changed, when no plan can be
     * made, such as too close to the date or with no recent figure.
     */
    private boolean planAgain(UUID userId, TargetsApi.Target goal, LocalDate due, LocalDate today) {
        List<MilestoneInput> kept = kept(userId, goal.id(), today);
        GoalsApi.MilestonePlan plan =
                milestones.plan(userId, new GoalsApi.MilestonePlanRequest(goal.id(), null, null, null, due, null));
        if (plan.problem() != null || plan.milestones().size() < 2) {
            return false;
        }
        List<MilestoneInput> all = new ArrayList<>(kept);
        all.addAll(plan.milestones().subList(0, plan.milestones().size() - 1));
        // Checked here, since a refusal inside the save would undo the whole change around it.
        List<Milestones.Point> points = all.stream()
                .map(m -> new Milestones.Point(m.value().doubleValue(), m.due()))
                .toList();
        if (all.isEmpty()
                || all.size() > settings.value(userId, "goals.maxMilestones").asInt() - 1
                || plan.start() == null
                || Milestones.problem(points, plan.start(), GoalsService.target(goal), due, today) != null) {
            return false;
        }
        milestones.save(userId, goal.id(), new GoalsApi.SaveMilestonesRequest(all, due));
        return true;
    }

    /**
     * The person changed a goal's figure, range or date (FR-GOAL-22): its milestones were planned
     * for the old target, so they're planned again from today's figure to the new one, with those
     * already passed kept as they were. When no plan can be made, or the goal no longer has a date,
     * they go, and it's judged on its whole line.
     */
    @EventListener
    void edited(TargetService.GoalEdited event) {
        UUID userId = event.userId();
        if (store.get(userId, event.goalId()) == null) {
            return;
        }
        TargetsApi.Target goal = targets.get(userId, event.goalId());
        LocalDate today = loader.load(userId).today();
        boolean dated = goal.cadence() == TargetCadence.BY_DATE && goal.validTo() != null;
        if (!dated || !planAgain(userId, goal, goal.validTo(), today)) {
            milestones.clear(userId, goal.id());
        }
    }

    /**
     * What's left, from today's figure, spread over the remaining milestones' dates, on the straight
     * line to the target. Reached and passed-by milestones stay as they were, never marked reached.
     */
    private void replan(UUID userId, TargetsApi.Target goal, LocalDate today) {
        active(goal);
        GoalProgress progress = progress(userId, goal.id(), today);
        if (progress.milestones() == null || progress.value() == null || progress.due() == null) {
            throw Problems.badRequest("There's nothing to re-plan: it has no milestones, or no recent figure.");
        }
        double now = progress.value();
        double target = GoalsService.target(goal);
        long span = Math.max(1, ChronoUnit.DAYS.between(today, progress.due()));
        double step = MilestoneService.step(goal.unit(), goal.metric());
        List<MilestoneInput> all = new ArrayList<>();
        for (GoalMilestone m : progress.milestones().items()) {
            if (m.last()) {
                continue;
            }
            boolean open = m.state() == MilestoneState.NEXT || m.state() == MilestoneState.AHEAD;
            double value = m.value();
            if (open) {
                long gone = ChronoUnit.DAYS.between(today, m.due());
                value = Milestones.round(now + (target - now) * gone / span, step);
            }
            all.add(new MilestoneInput(BigDecimal.valueOf(value), m.due()));
        }
        milestones.save(userId, goal.id(), new GoalsApi.SaveMilestonesRequest(all, null));
    }

    /**
     * Judges a paused goal again. With {@code shift}, its date and the milestones still open when it
     * was paused move back by the days it was paused (FR-GOAL-22).
     */
    private void resume(UUID userId, TargetsApi.Target goal, boolean shift, LocalDate today) {
        LocalDate pausedOn =
                pauses.resume(userId, goal.id()).orElseThrow(() -> Problems.badRequest("That goal isn't paused."));
        long days = ChronoUnit.DAYS.between(pausedOn, today);
        if (!shift || days <= 0 || goal.cadence() != TargetCadence.BY_DATE || goal.validTo() == null) {
            return;
        }
        MilestoneStore.Stored stored = store.get(userId, goal.id());
        if (stored != null) {
            store.put(
                    userId,
                    goal.id(),
                    stored.start(),
                    stored.milestones().stream()
                            .map(m -> m.due().isBefore(pausedOn)
                                    ? m
                                    : new Milestones.Saved(m.value(), m.due().plusDays(days), m.plannedOn()))
                            .toList());
        }
        targets.update(
                userId,
                goal.id(),
                new TargetsApi.UpdateTargetRequest(
                        goal.version(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        new ContextApi.Validity(goal.validFrom(), goal.validTo().plusDays(days)),
                        null));
    }

    /** Milestones whose dates have passed, as they were. */
    private List<MilestoneInput> kept(UUID userId, UUID goalId, LocalDate today) {
        MilestoneStore.Stored stored = store.get(userId, goalId);
        if (stored == null) {
            return List.of();
        }
        return stored.milestones().stream()
                .filter(m -> m.due().isBefore(today))
                .map(m -> new MilestoneInput(BigDecimal.valueOf(m.value()), m.due()))
                .toList();
    }

    private GoalProgress progress(UUID userId, UUID goalId, LocalDate today) {
        return goals.progressBound(userId, today).goals().stream()
                .filter(g -> g.id().equals(goalId))
                .findFirst()
                .orElseThrow(() -> Problems.badRequest("That goal isn't active today."));
    }

    private void clearMilestones(UUID userId, TargetsApi.Target goal) {
        if (store.get(userId, goal.id()) != null) {
            milestones.clear(userId, goal.id());
        }
    }

    private static void active(TargetsApi.Target goal) {
        if (goal.status() != TargetStatus.CONFIRMED) {
            throw Problems.badRequest("Only an active goal can be changed this way.");
        }
    }
}
