package app.relentless.ownai;

import app.relentless.ai.PersonalAi;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * What the three wire formats share (ADR 0013): reading the app's Messages API request, and writing
 * a Messages API answer from what a provider sent back.
 */
final class Translation {

    static final JsonNodeFactory NODES = JsonNodeFactory.instance;
    static final JsonMapper JSON = JsonMapper.builder().build();

    private Translation() {}

    /** The system prompt as one piece of text. */
    static String system(JsonNode request) {
        JsonNode system = request.path("system");
        if (system.isString()) {
            return system.stringValue();
        }
        List<String> parts = new ArrayList<>();
        for (JsonNode block : system) {
            if (block.path("text").isString()) {
                parts.add(block.path("text").stringValue());
            }
        }
        return String.join("\n\n", parts);
    }

    /** The JSON schema the answer must follow, or null. */
    static JsonNode answerSchema(JsonNode request) {
        for (JsonNode format : List.of(request.path("output_config").path("format"), request.path("output_format"))) {
            if ("json_schema".equals(format.path("type").asString()) && format.has("schema")) {
                return format.get("schema");
            }
        }
        return null;
    }

    /** The task's effort as low, medium or high; null when none was asked for. */
    static String effort(JsonNode request) {
        String effort = request.path("output_config").path("effort").asString(null);
        if (effort == null) {
            return null;
        }
        return switch (effort) {
            case "low" -> "low";
            case "medium" -> "medium";
            default -> "high";
        };
    }

    /** An image block as a data URI, or its URL. */
    static String imageUrl(JsonNode block) {
        JsonNode source = block.path("source");
        if ("url".equals(source.path("type").asString())) {
            return source.path("url").asString();
        }
        return "data:" + source.path("media_type").asString("image/jpeg") + ";base64,"
                + source.path("data").asString();
    }

    /** A document block's text, when it's a plain-text document. */
    static String documentText(JsonNode block) {
        JsonNode source = block.path("source");
        return "text".equals(source.path("type").asString())
                ? source.path("data").asString("")
                : null;
    }

    /** A schema without the keywords a provider won't take (FR-OWN-10). */
    static JsonNode dropKeywords(JsonNode schema, Set<String> drop) {
        if (drop.isEmpty() || schema == null) {
            return schema;
        }
        JsonNode copy = schema.deepCopy();
        strip(copy, drop);
        return copy;
    }

    private static void strip(JsonNode node, Set<String> drop) {
        if (node instanceof ObjectNode object) {
            for (String key : new ArrayList<>(object.propertyNames())) {
                JsonNode child = object.get(key);
                if (key.equals("properties") && child instanceof ObjectNode properties) {
                    // Its keys are the app's own property names, which may match a keyword: only their schemas change.
                    for (String name : properties.propertyNames()) {
                        strip(properties.get(name), drop);
                    }
                } else if (drop.contains(key)) {
                    object.remove(key);
                } else {
                    strip(child, drop);
                }
            }
        } else if (node instanceof ArrayNode array) {
            for (JsonNode child : array) {
                strip(child, drop);
            }
        }
    }

    /** Text from a tool result's content, with any images left to the caller. */
    static String toolResultText(JsonNode block) {
        JsonNode content = block.path("content");
        String text;
        if (content.isString()) {
            text = content.stringValue();
        } else {
            List<String> parts = new ArrayList<>();
            for (JsonNode part : content) {
                if ("text".equals(part.path("type").asString())) {
                    parts.add(part.path("text").asString());
                }
            }
            text = String.join("\n", parts);
        }
        return block.path("is_error").asBoolean(false) ? "Error: " + text : text;
    }

    static List<JsonNode> toolResultImages(JsonNode block) {
        List<JsonNode> images = new ArrayList<>();
        for (JsonNode part : block.path("content")) {
            if ("image".equals(part.path("type").asString())) {
                images.add(part);
            }
        }
        return images;
    }

    /** A tool call's arguments as an object; arguments that aren't JSON are kept so validation can say so. */
    static JsonNode arguments(String raw) {
        if (raw == null || raw.isBlank()) {
            return NODES.objectNode();
        }
        try {
            JsonNode parsed = JSON.readTree(raw);
            if (parsed.isObject()) {
                return parsed;
            }
        } catch (JacksonException e) {
            // Falls through: the tool's validation answers the model with the error (FR-OWN-10).
        }
        ObjectNode wrapped = NODES.objectNode();
        wrapped.put("_unreadable_arguments", raw);
        return wrapped;
    }

    /** A tool call id the Messages API accepts. */
    static String toolId(String id) {
        if (id == null || id.isBlank()) {
            return "call_" + UUID.randomUUID().toString().replace("-", "");
        }
        String clean = id.replaceAll("[^a-zA-Z0-9_-]", "_");
        return clean.length() > 200 ? clean.substring(0, 200) : clean;
    }

    // --- What a person's own AI keeps to itself (FR-OWN-10) ---

    /** A redacted thinking block carrying a provider's opaque state, for that provider only. */
    static ObjectNode carried(String provider, String kind, JsonNode state) {
        ObjectNode block = NODES.objectNode();
        block.put("type", "redacted_thinking");
        String payload = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(JSON.writeValueAsString(state).getBytes(StandardCharsets.UTF_8));
        block.put("data", PersonalAi.CARRIED + provider + ":" + kind + ":" + payload);
        return block;
    }

    /** What a carried block holds, when it's this provider's and of this kind; null otherwise. */
    static JsonNode carriedState(JsonNode block, String provider, String kind) {
        if (!"redacted_thinking".equals(block.path("type").asString())) {
            return null;
        }
        String prefix = PersonalAi.CARRIED + provider + ":" + kind + ":";
        String data = block.path("data").asString("");
        if (!data.startsWith(prefix)) {
            return null;
        }
        try {
            return JSON.readTree(
                    new String(Base64.getUrlDecoder().decode(data.substring(prefix.length())), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException | JacksonException e) {
            return null;
        }
    }

    static boolean isCarried(JsonNode block) {
        return "redacted_thinking".equals(block.path("type").asString())
                && block.path("data").asString("").startsWith(PersonalAi.CARRIED);
    }

    // --- The answer, as a Messages API message ---

    /** A Messages API answer; {@code model} names the person's model, so the ledger never prices it (FR-OWN-09). */
    static ObjectNode message(
            Target target, ArrayNode content, String stopReason, long input, long output, long cacheRead) {
        ObjectNode message = NODES.objectNode();
        message.put("id", "msg_own_" + UUID.randomUUID().toString().replace("-", ""));
        message.put("type", "message");
        message.put("role", "assistant");
        message.put("model", ledgerModel(target));
        message.set("content", content);
        message.put("stop_reason", stopReason);
        message.putNull("stop_sequence");
        ObjectNode usage = message.putObject("usage");
        usage.put("input_tokens", Math.max(0, input));
        usage.put("output_tokens", Math.max(0, output));
        usage.put("cache_read_input_tokens", Math.max(0, cacheRead));
        usage.put("cache_creation_input_tokens", 0);
        return message;
    }

    /**
     * How a call on a person's own AI is named in the usage ledger: never a catalogue model, so it's
     * costed at A$0 (FR-OWN-09). A self-hosted model's name isn't kept, since it can say something
     * about the person's own setup.
     */
    static String ledgerModel(Target target) {
        String model = target.provider().selfHosted() ? "model" : target.model();
        return PersonalAi.LEDGER_PREFIX + target.provider().id() + "/" + model;
    }

    static ObjectNode text(String text) {
        ObjectNode block = NODES.objectNode();
        block.put("type", "text");
        block.put("text", text);
        return block;
    }

    static ObjectNode toolUse(String id, String name, JsonNode input) {
        ObjectNode block = NODES.objectNode();
        block.put("type", "tool_use");
        block.put("id", toolId(id));
        block.put("name", name);
        block.set("input", input);
        return block;
    }

    /** The instruction that stands in for a JSON schema where the model can't hold to one (FR-OWN-04). */
    static String schemaInstruction(JsonNode schema) {
        return "Answer with one JSON object only, with no other text and no code fence, that follows this"
                + " JSON Schema:\n" + JSON.writeValueAsString(schema);
    }
}
