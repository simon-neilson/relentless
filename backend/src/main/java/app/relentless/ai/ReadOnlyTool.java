package app.relentless.ai;

import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import tools.jackson.databind.JsonNode;

/**
 * A feature's read tool, offered through the registry (SPEC §6.4): the engine's {@code get_stats}
 * and {@code get_trend}, training's reports and {@code get_sync_status}. It reads only, so it runs
 * in the call's transaction and never pauses. Input it can't use ({@link IllegalArgumentException})
 * goes back to Claude as an error with the reason, so it can correct itself.
 *
 * @param inputSchema made strict with {@link ToolSchemas#strict}
 */
public record ReadOnlyTool(
        String name,
        String description,
        Map<String, Object> inputSchema,
        Set<String> tasks,
        Function<ToolCall, JsonNode> reader)
        implements AiTool {

    /** The tasks that get the features' read tools. The coach takes them through its own toolbox. */
    public static final Set<String> TASKS = Set.of("assistant");

    public ReadOnlyTool {
        inputSchema = ToolSchemas.strict(inputSchema);
        tasks = Set.copyOf(tasks);
    }

    public ReadOnlyTool(
            String name, String description, Map<String, Object> inputSchema, Function<ToolCall, JsonNode> reader) {
        this(name, description, inputSchema, TASKS, reader);
    }

    @Override
    public ToolResult run(ToolCall call) {
        try {
            return ToolResult.ok(reader.apply(call));
        } catch (IllegalArgumentException e) {
            return ToolResult.error(e.getMessage() == null ? "The tool couldn't use that input." : e.getMessage());
        }
    }
}
