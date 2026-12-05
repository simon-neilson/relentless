package app.relentless.training;

import static app.relentless.training.TrainingProblems.problem;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Starting a session, from the block's template or by name (FR-TRN-07, FR-TRN-27). Ids may come
 * from the phone, so starting again with a known id returns that session (FR-TRN-15). Part of
 * {@link WorkoutService}.
 */
@Component
class WorkoutStarts {

    private final WorkoutSessionRepository sessions;
    private final WorkoutExerciseRepository workoutExercises;
    private final ExerciseService exercises;
    private final UserCalendar calendar;
    private final SessionEnergy energy;
    private final WorkoutOverview overview;
    private final WorkoutReads reads;
    private final Clock clock;

    WorkoutStarts(
            WorkoutSessionRepository sessions,
            WorkoutExerciseRepository workoutExercises,
            ExerciseService exercises,
            UserCalendar calendar,
            SessionEnergy energy,
            WorkoutOverview overview,
            WorkoutReads reads,
            Clock clock) {
        this.sessions = sessions;
        this.workoutExercises = workoutExercises;
        this.exercises = exercises;
        this.calendar = calendar;
        this.energy = energy;
        this.overview = overview;
        this.reads = reads;
        this.clock = clock;
    }

    WorkoutApi.WorkoutView start(UUID userId, WorkoutApi.StartWorkoutRequest request) {
        if (request.id() != null) {
            Optional<WorkoutSession> existing = sessions.findByIdAndUserId(request.id(), userId);
            if (existing.isPresent()) {
                return overview.view(userId, existing.get());
            }
        }
        sessions.findByUserIdAndStatus(userId, WorkoutStatus.ACTIVE).ifPresent(s -> {
            throw problem(HttpStatus.CONFLICT, "Finish or discard the session under way first.");
        });
        Instant startedAt = request.startedAt() == null ? clock.instant() : request.startedAt();
        if (startedAt.isAfter(clock.instant().plus(Duration.ofMinutes(5)))) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "A session can't start in the future.");
        }
        UUID id = request.id() == null ? UUID.randomUUID() : request.id();
        SessionTemplate template = null;
        Block block = null;
        if (request.sessionTemplateId() != null) {
            block = reads.blockWith(userId, request.sessionTemplateId());
            template = block.getSessions().stream()
                    .filter(s -> Objects.equals(s.getId(), request.sessionTemplateId()))
                    .findFirst()
                    .orElseThrow();
        } else if (request.name() == null || request.name().isBlank()) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "Name a session that isn't from your block.");
        }
        String name = request.name() != null && !request.name().isBlank()
                ? request.name().strip()
                : template.getName();
        WorkoutSession session = new WorkoutSession(id, userId, name, startedAt, calendar.dateOf(userId, startedAt));
        // Its type: the one picked, its template's, or what Train always was (FR-TRN-39).
        session.setSessionTypeId(
                energy.typeFor(userId, request.sessionTypeId(), template == null ? null : template.getSessionTypeId()));
        if (template != null) {
            Integer week = request.weekNo();
            if (week == null) {
                week = block.getStatus() == BlockStatus.ACTIVE
                        ? Math.min(reads.cursor(userId, block).weekNo(), block.getWeeks())
                        : 1;
            }
            if (week > block.getWeeks()) {
                throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "That block has " + block.getWeeks() + " weeks.");
            }
            session.planFrom(block.getId(), week, template.getId());
        }
        sessions.saveAndFlush(session);
        if (template != null) {
            Map<UUID, Exercise> library = exercises.byId(
                    userId,
                    template.getExercises().stream()
                            .map(TemplateExercise::getExerciseId)
                            .toList());
            Map<UUID, LearnedDefaults.Learned> learnt = overview.learn(userId, library.keySet(), startedAt, id);
            List<UUID> ids = request.exerciseIds();
            if (ids != null && ids.size() != template.getExercises().size()) {
                throw problem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "Give one id for each of the session's "
                                + template.getExercises().size() + " exercises.");
            }
            List<WorkoutExercise> planned = new ArrayList<>();
            int position = 0;
            for (TemplateExercise t : template.getExercises()) {
                UUID exerciseId = ids == null ? UUID.randomUUID() : ids.get(position);
                position++;
                WorkoutExercise we = new WorkoutExercise(exerciseId, userId, id);
                int rest = t.getRestSeconds() != null
                        ? t.getRestSeconds()
                        : library.get(t.getExerciseId()).getDefaultRestSeconds();
                we.set(
                        t.getOrd(),
                        t.getExerciseId(),
                        t.getId(),
                        LearnedDefaults.plannedSets(t.getSets(), learnt.get(t.getExerciseId())),
                        t.getRepMin(),
                        t.getRepMax(),
                        rest,
                        t.isSupersetWithNext());
                we.setRestAfter(t.isRestAfter());
                planned.add(we);
            }
            workoutExercises.saveAllAndFlush(planned);
        }
        return overview.view(userId, session);
    }
}
