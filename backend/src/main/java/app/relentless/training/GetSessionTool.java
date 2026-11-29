package app.relentless.training;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.JsonNode;

/** {@code get_session(date | id)}: one gym session in full (FR-TRN-10). */
@Component
class GetSessionTool implements TrainingTool {

    private final WorkoutService workouts;

    GetSessionTool(WorkoutService workouts) {
        this.workouts = workouts;
    }

    @Override
    public String name() {
        return "get_session";
    }

    @Override
    public String description() {
        return "A gym session in full: its exercises and sets, volume against the previous same session, pace,"
                + " personal records and calories. Give id (a session id from another tool) or date"
                + " (YYYY-MM-DD) and null for the other. A date can have more than one session; all are listed.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return TrainingTool.schema(Map.of(
                "id", Map.of("type", List.of("string", "null"), "description", "A session id, or null"),
                "date", Map.of("type", List.of("string", "null"), "description", "YYYY-MM-DD, or null")));
    }

    @Override
    public Object call(UUID userId, JsonNode input) {
        String id = text(input, "id");
        String date = text(input, "date");
        if (id != null) {
            UUID workoutId;
            try {
                workoutId = UUID.fromString(id);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("id must be a session id.", e);
            }
            try {
                return new Sessions(List.of(workouts.get(userId, workoutId)));
            } catch (ErrorResponseException e) {
                throw new IllegalArgumentException("There's no session with that id.", e);
            }
        }
        if (date == null) {
            throw new IllegalArgumentException("Give a session id or a date.");
        }
        LocalDate day;
        try {
            day = LocalDate.parse(date);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("date must be YYYY-MM-DD.", e);
        }
        List<WorkoutApi.WorkoutView> found = workouts.list(userId, day, day).workouts().stream()
                .filter(item -> item.occurredOn().equals(day))
                .map(item -> workouts.get(userId, item.id()))
                .toList();
        if (found.isEmpty()) {
            throw new IllegalArgumentException("There's no gym session on " + day + ".");
        }
        return new Sessions(found);
    }

    private static String text(JsonNode input, String field) {
        JsonNode value = input.get(field);
        return value == null || value.isNull() || value.asString("").isBlank() ? null : value.asString();
    }

    record Sessions(List<WorkoutApi.WorkoutView> sessions) {}
}
