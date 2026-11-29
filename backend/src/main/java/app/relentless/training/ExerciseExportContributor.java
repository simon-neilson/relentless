package app.relentless.training;

import app.relentless.privacy.ExportContributor;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports the exercise library, archived exercises included (FR-DATA-01). */
@Component
@Order(60)
class ExerciseExportContributor implements ExportContributor {

    private final ExerciseService exercises;

    ExerciseExportContributor(ExerciseService exercises) {
        this.exercises = exercises;
    }

    @Override
    public String section() {
        return "exercises";
    }

    @Override
    public ExerciseApi.ExercisesResponse export(UUID userId) {
        return exercises.list(userId, null, null, null, true);
    }
}
