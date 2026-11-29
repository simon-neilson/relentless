package app.relentless.ai;

import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * What a tool returns.
 *
 * @param content what Claude sees, trimmed to what it needs (§6.8)
 * @param error the call failed; content says why
 * @param events what the app shows, such as entries logged with Undo
 * @param pause a question or confirmation the loop waits on; its answer becomes the tool's result
 * @param estimatesReused known numbers reused from the library or estimate cache (FR-FOOD-09)
 * @param escalate move the rest of the turn to the task's escalation model (FR-AI-03)
 */
public record ToolResult(
        JsonNode content,
        boolean error,
        List<AgentEvent> events,
        AgentEvent.Question pause,
        int estimatesReused,
        boolean escalate) {

    public static ToolResult ok(JsonNode content, AgentEvent... events) {
        return new ToolResult(content, false, List.of(events), null, 0, false);
    }

    public static ToolResult ok(String message, AgentEvent... events) {
        return ok(message(message), events);
    }

    public static ToolResult error(String message) {
        return new ToolResult(message(message), true, List.of(), null, 0, false);
    }

    /** Waits for the person: their answer, or their confirmation, becomes this call's result. */
    public static ToolResult pause(AgentEvent.Question question) {
        return new ToolResult(message("Waiting for the person."), false, List.of(), question, 0, false);
    }

    public ToolResult withEstimatesReused(int count) {
        return new ToolResult(content, error, events, pause, count, escalate);
    }

    public static ToolResult escalation(String message) {
        return new ToolResult(message(message), false, List.of(), null, 0, true);
    }

    static ObjectNode message(String text) {
        ObjectNode node = JsonNodeFactory.instance.objectNode();
        node.put("message", text);
        return node;
    }
}
