package app.relentless.training;

import static app.relentless.training.TrainingProblems.notFound;
import static app.relentless.training.TrainingProblems.problem;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Adding, changing, swapping, reordering and removing a session's exercises (FR-TRN-12). Part of
 * {@link WorkoutService}.
 */
@Component
class SessionExercises {

    private final WorkoutExerciseRepository workoutExercises;
    private final SetEntryRepository sets;
    private final ExerciseService exercises;
    private final WorkoutOverview overview;
    private final WorkoutRefreshes refreshes;
    private final WorkoutReads reads;

    SessionExercises(
            WorkoutExerciseRepository workoutExercises,
            SetEntryRepository sets,
            ExerciseService exercises,
            WorkoutOverview overview,
            WorkoutRefreshes refreshes,
            WorkoutReads reads) {
        this.workoutExercises = workoutExercises;
        this.sets = sets;
        this.exercises = exercises;
        this.overview = overview;
        this.refreshes = refreshes;
        this.reads = reads;
    }

    // --- Exercises within a session (FR-TRN-12) ---

    WorkoutApi.WorkoutView addExercise(UUID userId, UUID workoutId, WorkoutApi.AddWorkoutExerciseRequest request) {
        WorkoutSession session = reads.load(userId, workoutId);
        if (request.id() != null
                && workoutExercises.findByIdAndUserId(request.id(), userId).isPresent()) {
            return reads.view(userId, session);
        }
        Exercise exercise = exercises.load(userId, request.exerciseId());
        List<WorkoutExercise> current = new ArrayList<>(workoutExercises.findBySessionIdOrderByOrdAsc(session.getId()));
        if (current.size() >= 50) {
            throw problem(HttpStatus.CONFLICT, "A session can have at most 50 exercises.");
        }
        int repMin = request.repMin() == null ? 8 : request.repMin();
        int repMax = request.repMax() == null ? Math.max(repMin, 12) : request.repMax();
        if (repMin > repMax) {
            throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "A rep range runs from the lower number to the higher.");
        }
        WorkoutExercise added =
                new WorkoutExercise(request.id() == null ? UUID.randomUUID() : request.id(), userId, session.getId());
        added.set(
                0,
                exercise.getId(),
                null,
                request.sets() != null
                        ? request.sets()
                        : LearnedDefaults.plannedSets(
                                3,
                                overview.learn(
                                                userId,
                                                Set.of(exercise.getId()),
                                                session.getStartedAt(),
                                                session.getId())
                                        .get(exercise.getId())),
                repMin,
                repMax,
                request.restSeconds() == null ? exercise.getDefaultRestSeconds() : request.restSeconds(),
                false);
        int at = request.ord() == null ? current.size() : Math.min(request.ord(), current.size());
        current.add(at, added);
        renumber(current);
        workoutExercises.saveAllAndFlush(current);
        return reads.view(userId, session);
    }

    WorkoutApi.WorkoutView updateExercise(
            UUID userId, UUID workoutId, UUID workoutExerciseId, WorkoutApi.UpdateWorkoutExerciseRequest request) {
        WorkoutSession session = reads.load(userId, workoutId);
        WorkoutExercise we = workoutExercise(workoutExercises, userId, session, workoutExerciseId);
        if (request.exerciseId() != null && !request.exerciseId().equals(we.getExerciseId())) {
            Exercise swapTo = exercises.load(userId, request.exerciseId());
            we.swapTo(swapTo.getId());
            List<SetEntry> logged = sets.findBySessionIdOrderBySetNoAsc(session.getId()).stream()
                    .filter(s -> s.getWorkoutExerciseId().equals(we.getId()))
                    .toList();
            for (SetEntry s : logged) {
                s.moveTo(swapTo.getId());
                s.recount(swapTo.getWeightRule(), SetQuantities.recounted(swapTo, s));
            }
            sets.saveAll(logged);
        }
        if (request.plannedSets() != null) {
            we.setPlannedSets(request.plannedSets());
            // Fewer sets than warm-ups planned leaves only warm-ups.
            we.setWarmupSets(Math.min(we.getWarmupSets(), request.plannedSets()));
        }
        if (request.warmupSets() != null) {
            if (request.warmupSets() > we.getPlannedSets()) {
                throw problem(HttpStatus.UNPROCESSABLE_CONTENT, "There can't be more warm-ups than sets.");
            }
            we.setWarmupSets(request.warmupSets());
        }
        if (request.repMin() != null || request.repMax() != null) {
            int min = request.repMin() == null ? we.getRepMin() : request.repMin();
            int max = request.repMax() == null ? we.getRepMax() : request.repMax();
            if (min > max) {
                throw problem(
                        HttpStatus.UNPROCESSABLE_CONTENT, "A rep range runs from the lower number to the higher.");
            }
            we.setRepRange(min, max);
        }
        if (request.restSeconds() != null) {
            we.setRestSeconds(request.restSeconds());
        }
        List<WorkoutExercise> all = new ArrayList<>(workoutExercises.findBySessionIdOrderByOrdAsc(session.getId()));
        if (request.ord() != null) {
            all.removeIf(w -> Objects.equals(w.getId(), we.getId()));
            all.add(Math.min(request.ord(), all.size()), we);
            renumber(all);
        }
        workoutExercises.saveAllAndFlush(all);
        sets.flush();
        if (session.isFinished()) {
            refreshes.refreshEdited(userId, session);
        }
        return reads.view(userId, session);
    }

    WorkoutApi.WorkoutView removeExercise(UUID userId, UUID workoutId, UUID workoutExerciseId) {
        WorkoutSession session = reads.load(userId, workoutId);
        WorkoutExercise we = workoutExercise(workoutExercises, userId, session, workoutExerciseId);
        workoutExercises.delete(we);
        workoutExercises.flush();
        List<WorkoutExercise> rest = new ArrayList<>(workoutExercises.findBySessionIdOrderByOrdAsc(session.getId()));
        renumber(rest);
        workoutExercises.saveAllAndFlush(rest);
        if (session.isFinished()) {
            refreshes.refreshEdited(userId, session);
        }
        return reads.view(userId, session);
    }

    private static void renumber(List<WorkoutExercise> list) {
        for (int i = 0; i < list.size(); i++) {
            list.get(i).setOrd(i);
        }
    }

    static WorkoutExercise workoutExercise(
            WorkoutExerciseRepository workoutExercises, UUID userId, WorkoutSession session, UUID id) {
        return workoutExercises
                .findByIdAndUserId(id, userId)
                .filter(we -> we.getSessionId().equals(session.getId()))
                .orElseThrow(() -> notFound("exercise in this session"));
    }
}
