package app.relentless.coach.tools;

import app.relentless.ai.MedicalAlert;
import app.relentless.ai.RedFlags;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Puts a clear prompt to seek medical care at the top of the output (FR-COACH-08), with the
 * standard care line for its level.
 */
@Component
class RaiseMedicalAlertTool implements CoachTool {

    private static final int MAX_TEXT = 400;

    private final RedFlags redFlags;
    private final JsonMapper json;

    RaiseMedicalAlertTool(RedFlags redFlags, JsonMapper json) {
        this.redFlags = redFlags;
        this.json = json;
    }

    @Override
    public String name() {
        return "raise_medical_alert";
    }

    @Override
    public String description() {
        return "Show a clear prompt to seek medical care above what you write. Use it when the user's data,"
                + " words or context show a warning sign: one listed in their Health & medical context, or a common"
                + " red flag such as chest pain, fainting or a sustained irregular heartbeat. urgent means seek care"
                + " now; see_doctor means book a doctor soon. The app adds the standard words about emergency"
                + " services. Still say it plainly in your text too.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
                "type", "object",
                "properties",
                        Map.of(
                                "level", Map.of("type", "string", "enum", List.of("urgent", "see_doctor")),
                                "signs",
                                        Map.of(
                                                "type",
                                                "string",
                                                "description",
                                                "What you noticed, in plain words, such as \"chest pain during"
                                                        + " training\""),
                                "advice",
                                        Map.of(
                                                "type",
                                                "string",
                                                "description",
                                                "What the user should do, in a sentence or two")),
                "required", List.of("level", "signs", "advice"));
    }

    @Override
    public ToolResult call(ToolCall call) {
        JsonNode input = call.input();
        String level = text(input, "level");
        String signs = text(input, "signs");
        String advice = text(input, "advice");
        if (level == null || signs == null || advice == null) {
            return ToolResult.error(json.createObjectNode().put("error", "level, signs and advice are all needed."));
        }
        MedicalAlert.Level parsed;
        try {
            parsed = MedicalAlert.Level.valueOf(level.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return ToolResult.error(json.createObjectNode().put("error", "level is urgent or see_doctor."));
        }
        call.notes().addAlert(new MedicalAlert(parsed, clip(signs), clip(advice), redFlags.careLine(parsed)));
        return ToolResult.ok(json.createObjectNode().put("shown", true));
    }

    private static String text(JsonNode input, String key) {
        JsonNode node = input == null ? null : input.get(key);
        return node != null && node.isString() && !node.stringValue().isBlank()
                ? node.stringValue().strip()
                : null;
    }

    private static String clip(String text) {
        return text.length() <= MAX_TEXT ? text : text.substring(0, MAX_TEXT);
    }
}
