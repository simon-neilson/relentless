package app.relentless.training;

import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

// INTEGRATION(M4): register these beans in the ai tool registry (strict schemas, user-scoped calls).
/**
 * A read tool Claude can call (SPEC §6.4): {@code get_block_grid}, {@code get_exercise_history}
 * and {@code get_muscle_volume}.
 *
 * <p><b>Seam to M4.</b> M4 owns the tool registry and the agent loop. Until they are on {@code
 * main}, training offers its tools as beans of this interface; the registry can collect them, or
 * wrap each in its own tool type. Each call is scoped to the user it is given and reads only.
 */
public interface TrainingTool {

    String name();

    String description();

    /** A strict JSON schema for the input: every property listed, no others allowed. */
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
