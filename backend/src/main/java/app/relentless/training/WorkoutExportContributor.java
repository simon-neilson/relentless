package app.relentless.training;

import app.relentless.privacy.ExportContributor;
import java.util.List;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports every training session with its sets and records (FR-DATA-01). */
@Component
@Order(72)
class WorkoutExportContributor implements ExportContributor {

    private final WorkoutService workouts;
    private final WorkoutSessionRepository sessions;

    WorkoutExportContributor(WorkoutService workouts, WorkoutSessionRepository sessions) {
        this.workouts = workouts;
        this.sessions = sessions;
    }

    @Override
    public String section() {
        return "trainingSessions";
    }

    @Override
    public List<WorkoutApi.WorkoutView> export(UUID userId) {
        return sessions.findAll().stream()
                .filter(s -> s.getUserId().equals(userId))
                .map(s -> workouts.view(userId, s))
                .toList();
    }
}
