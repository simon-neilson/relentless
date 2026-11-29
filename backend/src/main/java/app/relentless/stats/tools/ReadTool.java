package app.relentless.stats.tools;

import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * A read-only tool Claude can call (SPEC §6.4). The tool registry belongs to the {@code ai} package
 * (M4); until it's on main, the stats tools are offered through this minimal interface for it to
 * wrap.
 */
// INTEGRATION(M4): register StatsTools.tools() in the ai tool registry, adapting this interface.
public interface ReadTool {

    /** The tool's name, such as {@code get_stats}. */
    String name();

    String description();

    /** The JSON Schema of the tool's input. */
    JsonNode inputSchema();

    /** Runs the tool for the user. Throws IllegalArgumentException for input it can't use. */
    JsonNode call(UUID userId, JsonNode input);
}
