package app.relentless.assistant;

import app.relentless.ai.AiTool;
import app.relentless.ai.ToolCall;
import app.relentless.ai.ToolResult;
import app.relentless.logging.EntryService;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * The assistant's tools for logging, correcting and undoing (SPEC §6.4, FR-NLI-02), defined by
 * family: {@link ReadingTools}, {@link FoodLoggingTools}, {@link LoggingTools}, {@link
 * CorrectionTools} and {@link SettingsTools}. Every write goes through the same validated services
 * the app's forms use, with the tool call's idempotency key, so a retried loop never logs twice
 * (§6.6).
 *
 * <p>Claude never does the arithmetic: library foods and activities are scaled here, and unit
 * conversions happen in {@link EntryService} (P2). Known numbers from the library and the estimate
 * cache are reused and counted in the usage ledger (FR-FOOD-09).
 */
final class AssistantTools {

    static final Set<String> ASSISTANT = Set.of("assistant");
    static final Set<String> READERS = Set.of("assistant", "backfill", "photo");
    /** Everyday logging saves straight away, from typed or spoken input and from photos (FR-FOOD-01, FR-FOOD-04). */
    static final Set<String> LOGGERS = Set.of("assistant", "photo");

    static final List<String> SLOTS = List.of("breakfast", "lunch", "dinner", "snack", "drink");

    private AssistantTools() {}

    /** A tool defined by its parts. */
    record Tool(
            String name,
            String description,
            Map<String, Object> inputSchema,
            Set<String> tasks,
            Function<ToolCall, ToolResult> runner,
            java.util.function.UnaryOperator<ToolCall> preparer)
            implements AiTool {

        Tool(
                String name,
                String description,
                Map<String, Object> inputSchema,
                Set<String> tasks,
                Function<ToolCall, ToolResult> runner) {
            this(name, description, inputSchema, tasks, runner, call -> call);
        }

        @Override
        public ToolResult run(ToolCall call) {
            return runner.apply(call);
        }

        @Override
        public ToolCall prepare(ToolCall call) {
            return preparer.apply(call);
        }
    }
}
