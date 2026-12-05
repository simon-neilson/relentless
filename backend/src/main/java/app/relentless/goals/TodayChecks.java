package app.relentless.goals;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.context.targets.TargetService;
import app.relentless.drafts.DraftService;
import app.relentless.goals.GoalsApi.CheckKind;
import app.relentless.goals.GoalsApi.GoalAction;
import app.relentless.goals.GoalsApi.GoalMilestone;
import app.relentless.goals.GoalsApi.GoalProgress;
import app.relentless.goals.GoalsApi.MilestoneState;
import app.relentless.goals.GoalsApi.TodayCheck;
import app.relentless.settings.SettingsService;
import app.relentless.stats.Snapshot;
import app.relentless.stats.SnapshotLoader;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * To check on Today (FR-TRD-16): the things already waiting on the person's answer, newest first.
 * Every item is something already recorded or already asked; nothing is offered that didn't
 * happen (FR-TRN-45). An item left for {@code today.checkDays} days leaves the list, and what it was
 * about stays as it was.
 */
@Service
public class TodayChecks {

    /** The Log chat's tasks, where the coach's questions are asked. */
    private static final List<String> LOG_TASKS = List.of("assistant", "photo", "backfill");

    private final GoalsService goals;
    private final DraftService drafts;
    private final SettingsService settings;
    private final SnapshotLoader loader;
    private final RowLevelSecurity rowLevelSecurity;
    private final JdbcTemplate jdbc;
    private final TargetService targets;

    TodayChecks(
            GoalsService goals,
            DraftService drafts,
            SettingsService settings,
            SnapshotLoader loader,
            RowLevelSecurity rowLevelSecurity,
            JdbcTemplate jdbc,
            TargetService targets) {
        this.targets = targets;
        this.goals = goals;
        this.drafts = drafts;
        this.settings = settings;
        this.loader = loader;
        this.rowLevelSecurity = rowLevelSecurity;
        this.jdbc = jdbc;
    }

    /** What's waiting on the day, newest first. */
    @Transactional(readOnly = true)
    public GoalsApi.TodayChecks of(UUID userId, LocalDate date) {
        rowLevelSecurity.bindUser(userId);
        Snapshot snapshot = loader.load(userId);
        LocalDate oldest =
                date.minusDays(settings.value(userId, "today.checkDays").asInt() - 1L);
        List<TodayCheck> found = new ArrayList<>();
        for (GoalProgress goal : goals.progressBound(userId, date).goals()) {
            goalItem(goal, date).ifPresent(found::add);
        }
        for (var draft : drafts.list(userId).drafts()) {
            LocalDate since = draft.createdAt().atZone(snapshot.zone()).toLocalDate();
            found.add(new TodayCheck(
                    "draft:" + draft.id(),
                    CheckKind.DRAFT,
                    since,
                    null,
                    List.of(),
                    draft.id(),
                    draft.title(),
                    null,
                    null,
                    null));
        }
        found.addAll(coachQuestions(userId, snapshot));
        // Goals suggested from a section, or changes to them, waiting for a tap (D78).
        for (TargetService.Waiting w : targets.waitingBound(userId)) {
            found.add(new TodayCheck(
                    "target:" + w.proposal().id(),
                    CheckKind.GOAL_TO_CONFIRM,
                    w.since().atZone(snapshot.zone()).toLocalDate(),
                    null,
                    List.of(),
                    null,
                    null,
                    null,
                    w.proposal(),
                    w.replaces()));
        }
        // INTEGRATION(to-check): a session a device or connected source recorded as an Other
        // workout, with the person's types to pick from, most likely first, and Leave it (FR-TRN-39).
        return new GoalsApi.TodayChecks(
                date,
                found.stream()
                        .filter(c -> !c.since().isBefore(oldest) && !c.since().isAfter(date))
                        .sorted(Comparator.comparing(TodayCheck::since)
                                .reversed()
                                .thenComparing(TodayCheck::key))
                        .toList());
    }

    /** A goal waiting on an answer: reached, its date passed, or a milestone passed by. */
    static java.util.Optional<TodayCheck> goalItem(GoalProgress goal, LocalDate date) {
        List<GoalAction> actions = goal.actions() == null ? List.of() : goal.actions();
        if (actions.isEmpty()) {
            return java.util.Optional.empty();
        }
        CheckKind kind;
        LocalDate since;
        List<GoalAction> offered = actions;
        switch (actions.getFirst()) {
            case KEEP -> {
                kind = CheckKind.GOAL_REACHED;
                since = reachedOn(goal).orElse(date);
            }
            case MOVE_DATE -> {
                kind = CheckKind.GOAL_DATE_PASSED;
                since = goal.due() == null ? date : goal.due().plusDays(1);
            }
            case REPLAN -> {
                kind = CheckKind.MILESTONE_PASSED;
                since = passedBy(goal).orElse(date);
                // Re-plan, Keep the plan (leaving it as it is) or Move the date (FR-TRD-16).
                offered = List.of(GoalAction.REPLAN, GoalAction.MOVE_DATE);
            }
            default -> {
                return java.util.Optional.empty();
            }
        }
        return java.util.Optional.of(new TodayCheck(
                "goal:" + kind.name().toLowerCase(java.util.Locale.ROOT) + ":" + goal.id(),
                kind,
                since,
                goal,
                offered,
                null,
                null,
                null,
                null,
                null));
    }

    private static java.util.Optional<LocalDate> reachedOn(GoalProgress goal) {
        if (goal.milestones() == null) {
            return java.util.Optional.empty();
        }
        return goal.milestones().items().stream()
                .filter(GoalMilestone::last)
                .map(GoalMilestone::reachedOn)
                .filter(Objects::nonNull)
                .findFirst();
    }

    /** The day after the latest milestone passed by. */
    private static java.util.Optional<LocalDate> passedBy(GoalProgress goal) {
        if (goal.milestones() == null) {
            return java.util.Optional.empty();
        }
        return goal.milestones().items().stream()
                .filter(m -> m.state() == MilestoneState.PASSED)
                .map(m -> m.due().plusDays(1))
                .max(Comparator.naturalOrder());
    }

    /** Log chats where the coach is waiting on the person's answer. No words from them. */
    private List<TodayCheck> coachQuestions(UUID userId, Snapshot snapshot) {
        return jdbc.query(
                """
                select id, day, updated_at from conversation
                where user_id = ? and status = 'WAITING' and pending is not null and task = any (?)
                order by updated_at desc
                """,
                (rs, i) -> {
                    UUID id = rs.getObject(1, UUID.class);
                    Date day = rs.getDate(2);
                    LocalDate since = rs.getTimestamp(3)
                            .toInstant()
                            .atZone(snapshot.zone())
                            .toLocalDate();
                    return new TodayCheck(
                            "coach:" + id,
                            CheckKind.COACH_QUESTION,
                            since,
                            null,
                            List.of(),
                            null,
                            null,
                            day == null ? since : day.toLocalDate(),
                            null,
                            null);
                },
                userId,
                LOG_TASKS.toArray(String[]::new));
    }
}
