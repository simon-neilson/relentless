package app.relentless.training;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** {@code get_exercise_history(exercise, window)}: one exercise over time (FR-TRN-17). */
@Component
class GetExerciseHistoryTool implements TrainingTool {

    private final ReportService reports;
    private final ExerciseLookup lookup;

    GetExerciseHistoryTool(ReportService reports, ExerciseLookup lookup) {
        this.reports = reports;
        this.lookup = lookup;
    }

    @Override
    public String name() {
        return "get_exercise_history";
    }

    @Override
    public String description() {
        return "One exercise's history: each session's sets, top load, best estimated one-rep max (Epley)"
                + " and volume, the best sets, standing records, and how many weeks in a row it hasn't improved."
                + " exercise is its name or an alias as the user says it, or its id. weeks is how far back to"
                + " look, ending today.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return TrainingTool.schema(Map.of(
                "exercise", Map.of("type", "string", "description", "Name, alias or id"),
                "weeks",
                        Map.of(
                                "type",
                                "integer",
                                "minimum",
                                1,
                                "maximum",
                                260,
                                "description",
                                "Weeks back from today")));
    }

    @Override
    public Object call(UUID userId, JsonNode input) {
        UUID exerciseId = lookup.resolve(userId, input.path("exercise").asString(""));
        int weeks = input.path("weeks").asInt(12);
        LocalDate today = lookup.today(userId);
        return reports.exercise(userId, exerciseId, today.minusWeeks(Math.max(1, weeks)), today);
    }
}
