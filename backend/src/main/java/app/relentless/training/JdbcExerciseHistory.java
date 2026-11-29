package app.relentless.training;

import java.util.UUID;
import org.springframework.stereotype.Component;

/** Template entries and logged sets that refer to an exercise. */
@Component
class JdbcExerciseHistory implements ExerciseHistory {

    private final TemplateExerciseRepository templateExercises;

    JdbcExerciseHistory(TemplateExerciseRepository templateExercises) {
        this.templateExercises = templateExercises;
    }

    @Override
    public boolean isUsed(UUID userId, UUID exerciseId) {
        return templateExercises.existsByUserIdAndExerciseId(userId, exerciseId);
    }

    @Override
    public void move(UUID userId, Exercise from, Exercise to) {
        templateExercises.findByUserIdAndExerciseId(userId, from.getId()).forEach(item -> item.moveTo(to.getId()));
        templateExercises.flush();
    }

    @Override
    public void recount(UUID userId, Exercise exercise) {}
}
