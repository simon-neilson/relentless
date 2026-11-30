package app.relentless.ai;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * One call of a tool.
 *
 * @param day the person's current day, allowing for the cut-off hour
 * @param screen what's on the person's screen, if the app said (FR-NLI-04)
 * @param confirmed the person tapped to confirm this call's preview
 * @param prepared what the tool's {@link AiTool#prepare} worked out before it runs, such as the
 *     nutritionist's estimates; never anything Claude sent. Null when there's nothing.
 */
public record ToolCall(
        UUID userId,
        UUID conversationId,
        String task,
        String toolUseId,
        JsonNode input,
        LocalDate day,
        ZoneId zone,
        JsonNode screen,
        boolean confirmed,
        JsonNode prepared) {

    public ToolCall(
            UUID userId,
            UUID conversationId,
            String task,
            String toolUseId,
            JsonNode input,
            LocalDate day,
            ZoneId zone,
            JsonNode screen,
            boolean confirmed) {
        this(userId, conversationId, task, toolUseId, input, day, zone, screen, confirmed, null);
    }

    /** The same call, carrying what was worked out before it runs. */
    public ToolCall withPrepared(JsonNode prepared) {
        return new ToolCall(userId, conversationId, task, toolUseId, input, day, zone, screen, confirmed, prepared);
    }

    /** The key that makes a retried write change nothing (§6.6). */
    public String idempotencyKey() {
        return "ai:" + conversationId + ":" + toolUseId;
    }
}
