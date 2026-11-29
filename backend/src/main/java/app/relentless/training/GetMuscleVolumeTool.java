package app.relentless.training;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** {@code get_muscle_volume(window, by)}: weekly sets and volume by muscle or group (FR-TRN-18). */
@Component
class GetMuscleVolumeTool implements TrainingTool {

    private final ReportService reports;

    GetMuscleVolumeTool(ReportService reports) {
        this.reports = reports;
    }

    @Override
    public String name() {
        return "get_muscle_volume";
    }

    @Override
    public String description() {
        return "Weekly sets and volume (kg) credited to each muscle or muscle group over the last weeks, ending"
                + " this week. Primary muscles count fully and secondary ones at the user's secondary-muscle"
                + " weight (normally half). Use it to compare with the priorities in the Training context.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return TrainingTool.schema(Map.of(
                "weeks", Map.of("type", "integer", "minimum", 1, "maximum", 52),
                "by", Map.of("type", "string", "enum", List.of("muscle", "group"))));
    }

    @Override
    public Object call(UUID userId, JsonNode input) {
        String by = input.path("by").asString("group");
        if (!by.equals("muscle") && !by.equals("group")) {
            throw new IllegalArgumentException("by must be \"muscle\" or \"group\".");
        }
        return reports.muscles(userId, by.equals("group"), input.path("weeks").asInt(4), null);
    }
}
