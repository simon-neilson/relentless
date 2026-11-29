package app.relentless.coach.tools;

import tools.jackson.databind.JsonNode;

/**
 * What a tool returns to Claude.
 *
 * @param content a JSON object
 * @param error the call failed, for example because the input was invalid; Claude sees why
 */
public record ToolResult(JsonNode content, boolean error) {

    public static ToolResult ok(JsonNode content) {
        return new ToolResult(content, false);
    }

    public static ToolResult error(JsonNode content) {
        return new ToolResult(content, true);
    }
}
