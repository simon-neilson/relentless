package app.relentless.stats.tools;

import app.relentless.stats.InvalidWindowException;
import app.relentless.stats.StatsService;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * {@code get_stats} and {@code get_trend} (SPEC §6.4): Claude asks for the figures the user's context
 * says matter, and the engine computes them (P2). Both answer with coverage and provenance, so Claude
 * can say how much data stood behind a number.
 */
@Component
public class StatsTools {

    private static final String WINDOW = "last:30, last:30@2026-08-08, range:2026-01-01..2026-02-14, week,"
            + " week:2026-08-05, month, month:2026-08, since:2026-01-01 or all";

    private final StatsService stats;
    private final JsonMapper json;

    StatsTools(StatsService stats, JsonMapper json) {
        this.stats = stats;
        this.json = json;
    }

    /** Both tools, in a fixed order (SPEC §6.3). */
    public List<ReadTool> tools() {
        return List.of(getStats(), getTrend());
    }

    ReadTool getStats() {
        ObjectNode schema = object();
        ObjectNode properties = schema.putObject("properties");
        string(
                properties,
                "metric",
                "The metric, such as intake.kcal, intake.protein, alcohol.days, meals.count, meals.breakfast,"
                        + " activity.steps, activity.activeMinutes, activity.activeHours,"
                        + " activity.longestStillHours, weight.trend, measurement.waist, bmr.estimate, energy.balance"
                        + " or energy.balanceSmoothed. Sessions follow the person's own categories and types:"
                        + " sessions.<category>.count|minutes|days and"
                        + " sessions.<category>.<type>.count|minutes|days|<total>. Asking for one they don't have"
                        + " answers with the list of theirs.");
        string(properties, "window", "The period: " + WINDOW);
        ObjectNode aggregation = string(properties, "aggregation", "How the daily values become one figure");
        aggregation
                .putArray("enum")
                .add("sum")
                .add("mean")
                .add("median")
                .add("min")
                .add("max")
                .add("count")
                .add("first")
                .add("last")
                .add("delta")
                .add("perWeek")
                .add("slope");
        properties.putObject("series").put("type", "boolean").put("description", "Include the daily values");
        schema.putArray("required").add("metric").add("window").add("aggregation");
        return tool(
                "get_stats",
                "Computes one figure for a metric over a window, such as average protein over the last 7 days"
                        + " or drinking days per week this month. Returns null when there's no data. Always"
                        + " report coverage when it's low. confidence says how many readings stand behind the figure"
                        + " (NONE, FEW, EARLY from 3, FIRM from 7) with a note to qualify it with.",
                schema,
                (userId, input) -> stats.stat(
                        userId,
                        text(input, "metric"),
                        text(input, "window"),
                        text(input, "aggregation"),
                        input.path("series").asBoolean(false)));
    }

    ReadTool getTrend() {
        ObjectNode schema = object();
        ObjectNode properties = schema.putObject("properties");
        string(properties, "metric", "The metric, such as weight.trend, measurement.waist or intake.kcal");
        string(properties, "window", "The period: " + WINDOW);
        schema.putArray("required").add("metric").add("window");
        return tool(
                "get_trend",
                "A metric's trend over a window: the latest trend, its change and weekly slope, lows and"
                        + " highs, and the daily values with the trend. restartedOn is when the trend last started"
                        + " again from fresh readings; change and slope run from there inside the window."
                        + " confidence counts the readings since then, with a note to qualify it with.",
                schema,
                (userId, input) -> stats.trend(userId, text(input, "metric"), text(input, "window")));
    }

    private interface Handler {
        Object handle(UUID userId, JsonNode input);
    }

    private ReadTool tool(String name, String description, JsonNode schema, Handler handler) {
        return new ReadTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return description;
            }

            @Override
            public JsonNode inputSchema() {
                return schema.deepCopy();
            }

            @Override
            public JsonNode call(UUID userId, JsonNode input) {
                try {
                    return json.valueToTree(handler.handle(userId, input));
                } catch (InvalidWindowException e) {
                    throw new IllegalArgumentException(e.getMessage(), e);
                }
            }
        };
    }

    private ObjectNode object() {
        ObjectNode schema = json.createObjectNode();
        schema.put("type", "object");
        schema.put("additionalProperties", false);
        return schema;
    }

    private static ObjectNode string(ObjectNode properties, String name, String description) {
        return properties.putObject(name).put("type", "string").put("description", description);
    }

    private static String text(JsonNode input, String field) {
        JsonNode value = input.get(field);
        if (value == null || !value.isString() || value.stringValue().isBlank()) {
            throw new IllegalArgumentException(field + " is required");
        }
        return value.stringValue();
    }
}
