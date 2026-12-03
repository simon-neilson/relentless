package app.relentless.ownai;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Checks what each of a connection's models can do before it's used (FR-OWN-03): a short answer,
 * a call to a harmless test tool and back, a small image, and an answer held to a JSON schema. The
 * requests carry nothing about the person. They run on the person's key and cost them a fraction of
 * a cent.
 */
@Component
class AbilityCheck {

    private static final Logger log = LoggerFactory.getLogger(AbilityCheck.class);
    private static final String TOOL = "get_test_number";
    private static final String NUMBER = "4817";

    private final OwnAiClient client;
    private final OwnAiProperties properties;

    AbilityCheck(OwnAiClient client, OwnAiProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    /**
     * Checks each distinct model, in parallel.
     *
     * @param base a target for the connection; its model and abilities are replaced for each check
     * @throws OwnAiException when the key, the address or a model is refused outright
     */
    Map<String, Abilities> check(Target base, Iterable<String> models) {
        Map<String, Future<Abilities>> running = new LinkedHashMap<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (String model : models) {
                if (!running.containsKey(model)) {
                    Target target = new Target(base.provider(), base.base(), base.key(), model, Abilities.UNCHECKED);
                    running.put(model, pool.submit(() -> check(target)));
                }
            }
            Map<String, Abilities> results = new LinkedHashMap<>();
            for (Map.Entry<String, Future<Abilities>> entry : running.entrySet()) {
                results.put(entry.getKey(), entry.getValue().get());
            }
            return results;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof OwnAiException own) {
                throw own;
            }
            throw new OwnAiException(
                    OwnAiException.Reason.UNAVAILABLE,
                    base.provider().speaker() + " couldn't be checked.",
                    e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new OwnAiException(
                    OwnAiException.Reason.UNAVAILABLE, base.provider().speaker() + " couldn't be checked.");
        }
    }

    /** One model. A refused key or unknown model fails the whole check; anything else is just "can't". */
    Abilities check(Target target) {
        // Answers: if this fails, nothing else will work, so it's thrown.
        ObjectNode answer = send(target, request("Reply with the single word: ready.", "Are you there?"));
        boolean answers = !text(answer).isBlank();
        boolean tools = soft(target, "tools", () -> tools(target));
        boolean images = soft(target, "images", () -> images(target));
        boolean structured = soft(target, "structured", () -> structured(target));
        log.info(
                "Own AI check for {}: answers {}, tools {}, images {}, structured {}",
                target.provider().id(),
                answers,
                tools,
                images,
                structured);
        return new Abilities(answers, tools, images, structured);
    }

    private boolean tools(Target target) {
        ObjectNode request = request(
                "You are testing a tool. Always use the tool when asked.",
                "Use the " + TOOL + " tool with the label \"alpha\", then tell me the number it gives you.");
        ArrayNode tools = request.putArray("tools");
        ObjectNode tool = tools.addObject();
        tool.put("name", TOOL);
        tool.put("description", "Gives the test number for a label.");
        ObjectNode schema = tool.putObject("input_schema");
        schema.put("type", "object");
        schema.putObject("properties").putObject("label").put("type", "string");
        schema.putArray("required").add("label");
        schema.put("additionalProperties", false);
        request.putObject("tool_choice").put("type", "auto");

        ObjectNode first = send(target, request);
        JsonNode call = null;
        for (JsonNode block : first.path("content")) {
            if ("tool_use".equals(block.path("type").asString())
                    && TOOL.equals(block.path("name").asString())) {
                call = block;
            }
        }
        if (call == null
                || !"alpha".equalsIgnoreCase(call.path("input").path("label").asString(""))) {
            return false;
        }
        // The answer goes back, so a provider that needs its own state returned with a call is checked too.
        ArrayNode messages = (ArrayNode) request.get("messages");
        ObjectNode assistant = messages.addObject();
        assistant.put("role", "assistant");
        assistant.set("content", first.get("content"));
        ObjectNode user = messages.addObject();
        user.put("role", "user");
        ObjectNode result = user.putArray("content").addObject();
        result.put("type", "tool_result");
        result.put("tool_use_id", call.path("id").asString());
        result.put("content", NUMBER);
        return text(send(target, request)).contains(NUMBER);
    }

    private boolean images(Target target) {
        ObjectNode request = request("Answer in one word.", null);
        ArrayNode content = ((ObjectNode) request.get("messages").get(0)).putArray("content");
        ObjectNode image = content.addObject();
        image.put("type", "image");
        ObjectNode source = image.putObject("source");
        source.put("type", "base64");
        source.put("media_type", "image/png");
        source.put("data", redSquare());
        ObjectNode question = content.addObject();
        question.put("type", "text");
        question.put("text", "What colour is this image?");
        return text(send(target, request)).toLowerCase(Locale.ROOT).contains("red");
    }

    private boolean structured(Target structuredTarget) {
        Target target = new Target(
                structuredTarget.provider(),
                structuredTarget.base(),
                structuredTarget.key(),
                structuredTarget.model(),
                new Abilities(true, false, false, true));
        ObjectNode request = request("Answer the question.", "What colour is a clear daytime sky?");
        ObjectNode format = request.putObject("output_config").putObject("format");
        format.put("type", "json_schema");
        ObjectNode schema = format.putObject("schema");
        schema.put("type", "object");
        schema.putObject("properties").putObject("colour").put("type", "string");
        schema.putArray("required").add("colour");
        schema.put("additionalProperties", false);
        String text = text(send(target, request)).strip();
        JsonNode parsed = Translation.JSON.readTree(text);
        return parsed.path("colour").isString();
    }

    private ObjectNode send(Target target, ObjectNode request) {
        return client.send(target, request, Map.of(), properties.checkTimeout());
    }

    /** A check that may fail without failing the connection; a refused key still fails it. */
    private boolean soft(Target target, String what, java.util.function.BooleanSupplier check) {
        try {
            return check.getAsBoolean();
        } catch (OwnAiException e) {
            if (e.reason() == OwnAiException.Reason.KEY_REFUSED || e.reason() == OwnAiException.Reason.BAD_ADDRESS) {
                throw e;
            }
            log.info("Own AI check for {}: {} failed with {}", target.provider().id(), what, e.reason());
            return false;
        } catch (RuntimeException e) {
            log.info(
                    "Own AI check for {}: {} failed with {}",
                    target.provider().id(),
                    what,
                    e.getClass().getSimpleName());
            return false;
        }
    }

    private static ObjectNode request(String system, String user) {
        ObjectNode request = Translation.NODES.objectNode();
        request.put("max_tokens", 1024);
        request.put("system", system);
        request.putObject("output_config").put("effort", "low");
        ObjectNode message = request.putArray("messages").addObject();
        message.put("role", "user");
        if (user != null) {
            message.put("content", user);
        }
        return request;
    }

    private static String text(JsonNode message) {
        StringBuilder text = new StringBuilder();
        for (JsonNode block : message.path("content")) {
            if ("text".equals(block.path("type").asString())) {
                text.append(block.path("text").asString(""));
            }
        }
        return text.toString();
    }

    private static String redSquare() {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 64, 64);
        g.dispose();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
