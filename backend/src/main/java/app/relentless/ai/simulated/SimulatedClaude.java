package app.relentless.ai.simulated;

import com.anthropic.core.ObjectMappers;
import com.anthropic.errors.AnthropicIoException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Answers in place of Claude when {@code relentless.ai.gateway} is {@code simulated} (TEST-STRATEGY
 * §4.2, SPEC D40). Nothing is sent anywhere and nothing is paid for, but every task, stream, timeout
 * and ledger row runs as it would.
 *
 * <p>A task that asks for structured output gets a value made from its own JSON schema, so it
 * parses; anything else gets a short reply that says it's simulated. Words arrive after a wait and
 * at a rate like Claude's, and a set share of calls fails as an unreachable Claude does.
 *
 * <p>Prod never simulates: the app refuses to start if it's asked to.
 */
@Component
@ConditionalOnProperty(prefix = "relentless.ai", name = "gateway", havingValue = "simulated")
public final class SimulatedClaude {

    /** The reply to a request without a schema. */
    static final String REPLY = "This is a simulated reply. Claude isn't called in this environment.";

    private static final ObjectMapper JSON = ObjectMappers.jsonMapper();
    private static final int MAX_DEPTH = 8;
    private static final int CHARS_PER_TOKEN = 4;
    // Not for security; SecureRandom only so the analysis needs no exception.
    private static final SecureRandom CHANCE = new SecureRandom();

    private final SimulatedAiProperties.Simulated settings;

    SimulatedClaude(SimulatedAiProperties properties, Environment environment) {
        if (Arrays.asList(environment.getActiveProfiles()).contains("prod")) {
            throw new IllegalStateException(
                    "relentless.ai.gateway is simulated, but prod always calls Claude. Remove the setting.");
        }
        this.settings = properties.simulated();
    }

    /**
     * A Messages API response, as JSON, to the request whose body is {@code requestBody}. Its text
     * goes to {@code onText} in pieces, at Claude's pace.
     */
    String respond(Object requestBody, Consumer<String> onText) {
        JsonNode request = JSON.valueToTree(requestBody);
        if (CHANCE.nextDouble() < settings.failureRate()) {
            pause(settings.firstToken().toMillis());
            throw new AnthropicIoException("Simulated: Claude couldn't be reached");
        }
        JsonNode schema = request.path("output_config").path("format").path("schema");
        String text = schema.isObject() ? write(sample(schema, schema, 0)) : REPLY;

        pause(settings.firstToken().toMillis());
        int chunk = CHARS_PER_TOKEN * 4;
        long perChunk = Math.max(0, 4_000L / settings.tokensPerSecond());
        for (int i = 0; i < text.length(); i += chunk) {
            onText.accept(text.substring(i, Math.min(text.length(), i + chunk)));
            pause(perChunk);
        }

        ObjectNode message = JSON.createObjectNode();
        message.put("id", "msg_simulated_" + UUID.randomUUID().toString().replace("-", ""));
        message.put("type", "message");
        message.put("role", "assistant");
        message.put("model", request.path("model").asText("simulated"));
        message.putArray("content").addObject().put("type", "text").put("text", text);
        message.put("stop_reason", "end_turn");
        message.putNull("stop_sequence");
        ObjectNode usage = message.putObject("usage");
        // No tokens, so the usage ledger records the call at no cost.
        usage.put("input_tokens", 0);
        usage.put("output_tokens", 0);
        usage.put("cache_creation_input_tokens", 0);
        usage.put("cache_read_input_tokens", 0);
        return write(message);
    }

    /** A value that satisfies the schema: required properties, one item per array, enums' first value. */
    static JsonNode sample(JsonNode schema, JsonNode root, int depth) {
        JsonNode s = resolve(schema, root);
        if (depth > MAX_DEPTH) {
            return JSON.nullNode();
        }
        if (s.has("const")) {
            return s.get("const");
        }
        if (s.path("enum").isArray() && !s.get("enum").isEmpty()) {
            return s.get("enum").get(0);
        }
        for (String combinator : new String[] {"anyOf", "oneOf", "allOf"}) {
            if (s.path(combinator).isArray()) {
                for (JsonNode option : s.get(combinator)) {
                    if (!"null".equals(type(resolve(option, root)))) {
                        return sample(option, root, depth + 1);
                    }
                }
            }
        }
        String type = type(s);
        if (type == null) {
            type = s.has("properties") ? "object" : "string";
        }
        return switch (type) {
            case "object" -> {
                ObjectNode object = JSON.createObjectNode();
                JsonNode required = s.path("required");
                s.path("properties").properties().forEach(property -> {
                    boolean needed = !required.isArray() || contains(required, property.getKey());
                    if (needed) {
                        object.set(property.getKey(), sample(property.getValue(), root, depth + 1));
                    }
                });
                yield object;
            }
            case "array" -> {
                ArrayNode array = JSON.createArrayNode();
                int items = Math.max(1, s.path("minItems").asInt(1));
                for (int i = 0; i < items; i++) {
                    array.add(sample(s.path("items"), root, depth + 1));
                }
                yield array;
            }
            case "integer" -> JSON.getNodeFactory().numberNode(s.path("minimum").asLong(1));
            case "number" -> JSON.getNodeFactory().numberNode(s.path("minimum").asDouble(1));
            case "boolean" -> JSON.getNodeFactory().booleanNode(false);
            case "null" -> JSON.nullNode();
            default -> JSON.getNodeFactory().textNode(text(s));
        };
    }

    private static String text(JsonNode schema) {
        return switch (schema.path("format").asText("")) {
            case "date" -> LocalDate.now().toString();
            case "date-time" -> Instant.now().toString();
            case "uuid" -> UUID.randomUUID().toString();
            default -> "Simulated";
        };
    }

    private static JsonNode resolve(JsonNode schema, JsonNode root) {
        JsonNode s = schema;
        for (int hops = 0; s.has("$ref") && hops < MAX_DEPTH; hops++) {
            String ref = s.get("$ref").asText();
            s = ref.startsWith("#") ? root.at(ref.substring(1)) : JSON.missingNode();
        }
        return s;
    }

    private static String type(JsonNode schema) {
        JsonNode type = schema.path("type");
        if (type.isArray()) {
            for (JsonNode t : type) {
                if (!"null".equals(t.asText())) {
                    return t.asText();
                }
            }
            return "null";
        }
        return type.isTextual() ? type.asText() : null;
    }

    private static boolean contains(JsonNode array, String value) {
        for (JsonNode item : array) {
            if (value.equals(item.asText())) {
                return true;
            }
        }
        return false;
    }

    private static String write(JsonNode node) {
        try {
            return JSON.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void pause(long millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
