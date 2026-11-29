package app.relentless.training;

import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * A read tool Claude can call (SPEC §6.4): {@code get_program}, {@code get_session}, {@code
 * compare_sessions}, {@code get_block_grid}, {@code get_exercise_history} and {@code
 * get_muscle_volume}. {@link TrainingAiTools} registers each with the AI core's registry. Each call
 * is scoped to the user it is given and reads only.
 */
public interface TrainingTool {

    String name();

    String description();

    /**
     * The input's JSON schema: every property listed, no others allowed. The registry drops bounds
     * strict tool use doesn't take, so check them in {@link #call} too.
     */
    Map<String, Object> inputSchema();

    /**
     * @return a JSON-serialisable result
     * @throws IllegalArgumentException when the input doesn't name something that exists, with a
     *     message Claude can act on
     */
    Object call(UUID userId, JsonNode input);

    static Map<String, Object> schema(Map<String, Object> properties) {
        return Map.of(
                "type",
                "object",
                "properties",
                properties,
                "required",
                java.util.List.copyOf(properties.keySet()),
                "additionalProperties",
                false);
    }
}
