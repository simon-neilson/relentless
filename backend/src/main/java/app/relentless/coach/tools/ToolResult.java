package app.relentless.coach.tools;

import java.util.List;
import tools.jackson.databind.JsonNode;

/**
 * What a tool returns to Claude.
 *
 * @param content a JSON object
 * @param error the call failed, for example because the input was invalid; Claude sees why
 * @param images pictures sent with the content, such as processed body photos (FR-PHOTO-08); held only
 *     for this run, never stored with the output
 */
public record ToolResult(JsonNode content, boolean error, List<Image> images) {

    /**
     * @param caption said just before the picture, such as which photo it is
     * @param base64Png the picture, a PNG
     */
    public record Image(String caption, String base64Png) {}

    public ToolResult {
        images = images == null ? List.of() : List.copyOf(images);
    }

    public ToolResult(JsonNode content, boolean error) {
        this(content, error, List.of());
    }

    public static ToolResult ok(JsonNode content) {
        return new ToolResult(content, false);
    }

    public static ToolResult error(JsonNode content) {
        return new ToolResult(content, true);
    }

    public static ToolResult withImages(JsonNode content, List<Image> images) {
        return new ToolResult(content, false, images);
    }
}
