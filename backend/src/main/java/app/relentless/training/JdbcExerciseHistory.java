package app.relentless.training;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Template entries, session entries and logged sets that refer to an exercise. */
@Component
class JdbcExerciseHistory implements ExerciseHistory {

    private final TemplateExerciseRepository templateExercises;
    private final WorkoutExerciseRepository workoutExercises;
    private final SetEntryRepository sets;
    private final WorkoutSessionRepository sessions;

    JdbcExerciseHistory(
            TemplateExerciseRepository templateExercises,
            WorkoutExerciseRepository workoutExercises,
            SetEntryRepository sets,
            WorkoutSessionRepository sessions) {
        this.templateExercises = templateExercises;
        this.workoutExercises = workoutExercises;
        this.sets = sets;
        this.sessions = sessions;
    }

    @Override
    public boolean isUsed(UUID userId, UUID exerciseId) {
        return templateExercises.existsByUserIdAndExerciseId(userId, exerciseId)
                || workoutExercises.existsByUserIdAndExerciseId(userId, exerciseId)
                || sets.existsByUserIdAndExerciseId(userId, exerciseId);
    }

    @Override
    public Moved move(UUID userId, Exercise from, Exercise to) {
        List<TemplateExercise> templates = templateExercises.findByUserIdAndExerciseId(userId, from.getId());
        List<WorkoutExercise> entries = workoutExercises.findByUserIdAndExerciseId(userId, from.getId());
        List<SetEntry> moved = sets.findByUserIdAndExerciseId(userId, from.getId());
        templates.forEach(item -> item.moveTo(to.getId()));
        entries.forEach(item -> item.swapTo(to.getId()));
        moved.forEach(set -> set.moveTo(to.getId()));
        templateExercises.flush();
        workoutExercises.flush();
        sets.flush();
        return new Moved(
                templates.stream().map(TemplateExercise::getId).toList(),
                entries.stream().map(WorkoutExercise::getId).toList(),
                moved.stream().map(SetEntry::getId).toList(),
                earliest(userId, moved));
    }

    @Override
    public Optional<Instant> moveBack(UUID userId, Moved moved, UUID intoId, UUID backTo) {
        templateExercises.findAllById(moved.templateIds()).stream()
                .filter(item -> userId.equals(item.getUserId()) && intoId.equals(item.getExerciseId()))
                .forEach(item -> item.moveTo(backTo));
        workoutExercises.findAllById(moved.workoutIds()).stream()
                .filter(item -> userId.equals(item.getUserId()) && intoId.equals(item.getExerciseId()))
                .forEach(item -> item.swapTo(backTo));
        List<SetEntry> back = sets.findAllById(moved.setIds()).stream()
                .filter(set -> userId.equals(set.getUserId()) && intoId.equals(set.getExerciseId()))
                .toList();
        back.forEach(set -> set.moveTo(backTo));
        templateExercises.flush();
        workoutExercises.flush();
        sets.flush();
        return earliest(userId, back);
    }

    private Optional<Instant> earliest(UUID userId, List<SetEntry> of) {
        Set<UUID> touched = new HashSet<>();
        of.forEach(set -> touched.add(set.getSessionId()));
        return sessions.findByUserIdAndIdIn(userId, touched).stream()
                .map(WorkoutSession::getStartedAt)
                .min(Comparator.naturalOrder());
    }

    /**
     * Recounts every logged set under the exercise's current rule, using the bodyweight each set
     * saved (FR-TRN-22), and updates the stored volume of the sessions affected. A set that needs a
     * bodyweight it never saved keeps its counted load.
     */
    @Override
    public void recount(UUID userId, Exercise exercise) {
        List<SetEntry> logged = sets.findByUserIdAndExerciseId(userId, exercise.getId());
        Set<UUID> touched = new HashSet<>();
        for (SetEntry set : logged) {
            if (exercise.getWeightRule().needsBodyweight() && set.getBodyweightUsed() == null) {
                continue;
            }
            set.recount(
                    exercise.getWeightRule(),
                    TrainingMaths.kg(exercise.counted(set.getLoadEntered(), set.getBodyweightUsed())));
            touched.add(set.getSessionId());
        }
        sets.saveAllAndFlush(logged);
        for (WorkoutSession session : sessions.findByUserIdAndIdIn(userId, touched)) {
            if (session.getVolume() != null) {
                BigDecimal volume = TrainingMaths.volume(sets.findBySessionIdOrderBySetNoAsc(session.getId()).stream()
                        .map(SetEntry::figures)
                        .toList());
                session.setVolume(TrainingMaths.kg(volume));
            }
        }
        sessions.flush();
    }

    @Override
    public Set<UUID> withHistory(UUID userId) {
        return sets.exercisesWithHistory(userId);
    }
}
