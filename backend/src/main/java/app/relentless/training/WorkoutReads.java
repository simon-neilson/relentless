package app.relentless.training;

import static app.relentless.training.TrainingProblems.notFound;

import app.relentless.sessions.SessionRegistry;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * What a person's sessions are, without changing them: the block's next session (FR-TRN-07), a
 * clinician's plan's record (FR-TRN-43), a session's overview, the list and what's suggested.
 * Part of {@link WorkoutService}, which binds the person before each read.
 */
@Component
class WorkoutReads {

    private final WorkoutSessionRepository sessions;
    private final BlockService blocks;
    private final TrainingHistory history;
    private final WorkoutOverview overview;
    private final SessionEnergy energy;
    private final Clock clock;

    WorkoutReads(
            WorkoutSessionRepository sessions,
            BlockService blocks,
            TrainingHistory history,
            WorkoutOverview overview,
            SessionEnergy energy,
            Clock clock) {
        this.sessions = sessions;
        this.blocks = blocks;
        this.history = history;
        this.overview = overview;
        this.energy = energy;
        this.clock = clock;
    }

    /**
     * The session's category, which says how the coach reviews it (FR-TRN-41, FR-COACH-03); empty
     * if the session is gone.
     */
    Optional<SessionRegistry.Category> category(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .flatMap(session -> energy.type(userId, session))
                .map(SessionRegistry.Type::category);
    }

    /** Whether the user has this session. */
    boolean exists(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId).isPresent();
    }

    /** Whether the session was started from a clinician's plan (FR-TRN-43). */
    boolean fromClinicianPlan(UUID userId, UUID sessionId) {
        return sessions.findByIdAndUserId(sessionId, userId)
                .map(WorkoutSession::getSessionTemplateId)
                .flatMap(template -> blocks.template(userId, template))
                .map(SessionTemplate::isClinicianPlan)
                .orElse(false);
    }

    /** Sessions a record of a clinician's plan holds at most. */
    static final int PLAN_RECORD_SESSIONS = 60;

    /**
     * What was done of a clinician's plan since it was set or last reviewed (FR-TRN-43). It counts
     * sessions of the same plan in other blocks, such as a copy, which carries it over.
     */
    WorkoutApi.PlanRecord planRecord(UUID userId, UUID templateId) {
        SessionTemplate template = blocks.template(userId, templateId)
                .filter(SessionTemplate::isClinicianPlan)
                .orElseThrow(() -> TrainingProblems.notFound("clinician's plan"));
        String name = template.getName().strip();
        Set<UUID> same = blocks.all(userId).stream()
                .flatMap(b -> b.getSessions().stream())
                .filter(t -> t.isClinicianPlan() && t.getName().strip().equalsIgnoreCase(name))
                .map(SessionTemplate::getId)
                .collect(Collectors.toSet());
        LocalDate since = template.getSetOn();
        List<WorkoutSession> done = sessions
                .findByUserIdAndStatusAndSessionTemplateIdInOrderByStartedAtAsc(userId, WorkoutStatus.FINISHED, same)
                .stream()
                .filter(s -> since == null || !s.getOccurredOn().isBefore(since))
                .toList();
        List<WorkoutSession> latest = done.subList(Math.max(0, done.size() - PLAN_RECORD_SESSIONS), done.size());
        List<BlockApi.TemplateExerciseItem> planned = blocks.get(userId, template.getBlockId()).sessions().stream()
                .filter(s -> s.id().equals(templateId))
                .findFirst()
                .map(BlockApi.SessionItem::exercises)
                .orElse(List.of());
        return new WorkoutApi.PlanRecord(
                template.getName(),
                template.clinicianPlan(),
                since,
                planned,
                latest.stream().map(s -> overview.view(userId, s)).toList());
    }

    // --- The program cursor (FR-TRN-07, SPEC §5.6) ---

    WorkoutApi.NextSession next(UUID userId) {
        UUID activeWorkout = sessions.findByUserIdAndStatus(userId, WorkoutStatus.ACTIVE)
                .map(WorkoutSession::getId)
                .orElse(null);
        Optional<Block> active = blocks.active(userId);
        if (active.isEmpty() || active.get().getSessions().isEmpty()) {
            return new WorkoutApi.NextSession(
                    active.map(Block::getId).orElse(null),
                    active.map(Block::getName).orElse(null),
                    null,
                    active.map(Block::getWeeks).orElse(null),
                    null,
                    null,
                    0,
                    0,
                    null,
                    null,
                    false,
                    activeWorkout);
        }
        Block block = active.get();
        Cursor cursor = cursor(userId, block);
        if (cursor.complete()) {
            return new WorkoutApi.NextSession(
                    block.getId(),
                    block.getName(),
                    null,
                    block.getWeeks(),
                    null,
                    null,
                    0,
                    0,
                    null,
                    null,
                    true,
                    activeWorkout);
        }
        SessionTemplate template = cursor.template();
        Optional<WorkoutSession> previous = history.previousSame(userId, template.getName(), clock.instant(), null);
        Map<UUID, LearnedDefaults.Learned> learnt = overview.learn(
                userId,
                template.getExercises().stream()
                        .map(TemplateExercise::getExerciseId)
                        .collect(Collectors.toSet()),
                clock.instant(),
                null);
        return new WorkoutApi.NextSession(
                block.getId(),
                block.getName(),
                cursor.weekNo(),
                block.getWeeks(),
                template.getId(),
                template.getName(),
                template.getExercises().size(),
                template.getExercises().stream()
                        .mapToInt(t -> LearnedDefaults.plannedSets(t.getSets(), learnt.get(t.getExerciseId())))
                        .sum(),
                previous.map(WorkoutSession::getVolume).map(TrainingMaths::kg).orElse(null),
                previous.map(WorkoutSession::getId).orElse(null),
                false,
                activeWorkout);
    }

    /** Where the block is up to: the template after the last one finished, wrapping into the next week. */
    record Cursor(SessionTemplate template, int weekNo, boolean complete) {}

    Cursor cursor(UUID userId, Block block) {
        List<SessionTemplate> templates = block.getSessions();
        Map<UUID, Integer> position = new LinkedHashMap<>();
        for (int i = 0; i < templates.size(); i++) {
            position.put(templates.get(i).getId(), i);
        }
        List<WorkoutSession> done = sessions
                .findByUserIdAndBlockIdAndStatusOrderByStartedAtAsc(userId, block.getId(), WorkoutStatus.FINISHED)
                .stream()
                .filter(s -> s.getSessionTemplateId() != null && position.containsKey(s.getSessionTemplateId()))
                .filter(s -> s.getWeekNo() != null)
                .toList();
        int week = 1;
        int next = 0;
        if (!done.isEmpty()) {
            WorkoutSession last = done.getLast();
            week = last.getWeekNo();
            next = position.get(last.getSessionTemplateId()) + 1;
            if (next >= templates.size()) {
                next = 0;
                week++;
            }
        }
        if (week > block.getWeeks()) {
            return new Cursor(null, week, true);
        }
        return new Cursor(templates.get(next), week, false);
    }

    /** The block that holds a session template. */
    Block blockWith(UUID userId, UUID sessionTemplateId) {
        return blocks.all(userId).stream()
                .filter(b -> b.getSessions().stream().anyMatch(s -> Objects.equals(s.getId(), sessionTemplateId)))
                .findFirst()
                .orElseThrow(() -> notFound("session template"));
    }

    WorkoutApi.WorkoutView get(UUID userId, UUID workoutId) {
        return overview.view(userId, load(userId, workoutId));
    }

    /** Sessions newest first, optionally between two dates. */
    WorkoutApi.WorkoutsResponse list(UUID userId, LocalDate from, LocalDate to) {
        List<WorkoutSession> found = from == null && to == null
                ? sessions.findByUserIdAndStatusOrderByStartedAtDesc(userId, WorkoutStatus.FINISHED)
                : sessions.findByUserIdAndStatusAndOccurredOnBetweenOrderByStartedAtAsc(
                                userId,
                                WorkoutStatus.FINISHED,
                                from == null ? LocalDate.of(1900, 1, 1) : from,
                                to == null ? LocalDate.of(9999, 12, 31) : to)
                        .reversed();
        List<WorkoutApi.WorkoutItem> items = new ArrayList<>();
        UUID untyped = energy.trainDefault(userId);
        sessions.findByUserIdAndStatus(userId, WorkoutStatus.ACTIVE).ifPresent(s -> items.add(item(s, untyped)));
        found.forEach(s -> items.add(item(s, untyped)));
        return new WorkoutApi.WorkoutsResponse(items);
    }

    WorkoutApi.SuggestionsResponse suggestions(UUID userId, UUID workoutId) {
        WorkoutApi.WorkoutView view = overview.view(userId, load(userId, workoutId));
        List<WorkoutApi.SetSuggestion> pending = new ArrayList<>();
        for (WorkoutApi.ExerciseView e : view.exercises()) {
            for (WorkoutApi.SetView s : e.sets()) {
                if (!s.done() && s.suggestion() != null) {
                    pending.add(new WorkoutApi.SetSuggestion(e.id(), s.setNo(), s.suggestion()));
                }
            }
        }
        return new WorkoutApi.SuggestionsResponse(pending);
    }

    /** The session's overview, as every call here returns it. */
    WorkoutApi.WorkoutView view(UUID userId, WorkoutSession session) {
        return overview.view(userId, session);
    }

    /** A session for the list; one from before session types is {@code untyped}. */
    private static WorkoutApi.WorkoutItem item(WorkoutSession s, UUID untyped) {
        return new WorkoutApi.WorkoutItem(
                s.getId(),
                s.getName(),
                s.getWeekNo(),
                s.getStatus(),
                s.getOccurredOn(),
                s.getStartedAt(),
                s.getEndedAt(),
                TrainingMaths.kg(s.getVolume()),
                TrainingMaths.kg(s.getPreviousVolume()),
                s.getActiveKcal(),
                s.getSessionTypeId() == null ? untyped : s.getSessionTypeId());
    }

    WorkoutSession load(UUID userId, UUID workoutId) {
        return sessions.findByIdAndUserId(workoutId, userId).orElseThrow(() -> notFound("session"));
    }
}
