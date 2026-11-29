package app.relentless.stats.tools;

import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * A read-only tool Claude can call (SPEC §6.4). {@link StatsAiTools} registers each with the AI
 * core's registry, which is where the assistant and the coach take them from.
 */
public interface ReadTool {

    /** The tool's name, such as {@code get_stats}. */
    String name();

    String description();

    /** The JSON Schema of the tool's input. */
    JsonNode inputSchema();

    /** Runs the tool for the user. Throws IllegalArgumentException for input it can't use. */
    JsonNode call(UUID userId, JsonNode input);
}
