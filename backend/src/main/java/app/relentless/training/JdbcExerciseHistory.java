package app.relentless.training;

import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Template entries and logged sets that refer to an exercise. Blocks and sessions arrive in the
 * next pull requests; until then nothing refers to an exercise.
 */
@Component
class JdbcExerciseHistory implements ExerciseHistory {

    @Override
    public boolean isUsed(UUID userId, UUID exerciseId) {
        return false;
    }

    @Override
    public void move(UUID userId, Exercise from, Exercise to) {}

    @Override
    public void recount(UUID userId, Exercise exercise) {}
}
