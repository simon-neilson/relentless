package app.relentless.ai;

import java.util.Map;
import java.util.Set;

/**
 * A tool Claude can call (SPEC §6.4). Each feature contributes its tools as beans; the registry
 * offers each task the tools listed for it, in a fixed order so the prompt cache holds (§6.3).
 *
 * <p>{@link #run} is called inside a transaction bound to the user, one transaction per call, so a
 * write either happens fully or not at all (§6.6). Tools reach only that user's data. A tool that
 * throws an {@link org.springframework.web.ErrorResponseException} gives Claude its detail as an
 * error result, so it can correct itself.
 */
public interface AiTool {

    String name();

    /** What the tool does and when to use it, for Claude. */
    String description();

    /**
     * The input's JSON schema: an object schema with {@code properties} and {@code required}. Use
     * {@link ToolSchemas}. Keep to what strict tool use supports: no numeric or string bounds.
     */
    Map<String, Object> inputSchema();

    /** The tasks that get this tool. */
    Set<String> tasks();

    ToolResult run(ToolCall call);

    /**
     * Work done before {@link #run}, outside any transaction, such as a call to another model that
     * takes seconds (the nutritionist, FR-FOOD-01). It returns the call to run, usually {@link
     * ToolCall#withPrepared} with what it worked out. An {@link
     * org.springframework.web.ErrorResponseException} gives Claude its detail, as from {@code run}.
     */
    default ToolCall prepare(ToolCall call) {
        return call;
    }
}
