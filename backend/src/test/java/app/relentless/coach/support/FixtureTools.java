package app.relentless.coach.support;

import app.relentless.ai.AiTool;
import app.relentless.coach.tools.CoachTool;
import app.relentless.coach.tools.ToolCall;
import app.relentless.coach.tools.ToolResult;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Fixture stats for the tools other milestones provide (M4, M6, M7), so the coach can be tested and
 * evaluated before they land.
 *
 * <p>A fixture set is {@code src/test/resources/coach/fixtures/<name>.json}: a list of entries, each
 * with the {@code tool}, a {@code match} of input fields (a {@code window} field matches on the
 * window's {@code days} or {@code kind}), and the {@code result} to return. The first matching entry
 * wins. Anything unmatched answers as the engine does for no data: a null value with coverage 0.
 */
public class FixtureTools {

    public static final String STANDARD = "standard";

    private static final Pattern LAST_DAYS = Pattern.compile("last:(\\d+)(?:@.*)?");

    private final JsonMapper json;
    private final AtomicReference<JsonNode> entries = new AtomicReference<>();
    private final List<String> calls = new CopyOnWriteArrayList<>();

    public FixtureTools(JsonMapper json) {
        this.json = json;
        use(STANDARD);
    }

    /** Switches to another fixture set. */
    public void use(String name) {
        try (InputStream in = new ClassPathResource("coach/fixtures/" + name + ".json").getInputStream()) {
            entries.set(json.readTree(in));
        } catch (IOException e) {
            throw new UncheckedIOException("No fixture set called " + name, e);
        }
    }

    /**
     * The calls made since the last time this was asked, each with whether a fixture answered it, so
     * an eval can show what a model asked for that the fixtures don't cover.
     */
    public List<String> takeCalls() {
        List<String> taken = List.copyOf(calls);
        calls.clear();
        return taken;
    }

    /** A citable fixture tool of this name, answering from the current fixture set. */
    public CoachTool tool(String name) {
        return tool(name, null);
    }

    /**
     * A citable fixture tool that shows Claude the real tool's description and input schema, as the
     * app does, so an eval sees the same tools a person's coach does (SPEC §6.9). Without one, the
     * tool takes no input.
     */
    public CoachTool tool(String name, AiTool real) {
        return new CoachTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return real == null ? "Fixture " + name : real.description();
            }

            @Override
            public Map<String, Object> inputSchema() {
                return real == null
                        ? Map.of("type", "object", "properties", Map.of(), "required", List.of())
                        : real.inputSchema();
            }

            @Override
            public boolean citable() {
                return true;
            }

            @Override
            public ToolResult call(ToolCall call) {
                return ToolResult.ok(answer(name, call.input()));
            }
        };
    }

    ObjectNode answer(String tool, JsonNode input) {
        for (JsonNode entry : entries.get()) {
            if (entry.get("tool").stringValue().equals(tool) && matches(entry.get("match"), input)) {
                calls.add(tool + " " + input);
                return (ObjectNode) entry.get("result").deepCopy();
            }
        }
        calls.add(tool + " " + input + " (no fixture: no data)");
        ObjectNode none = json.createObjectNode();
        none.putNull("value");
        return none.put("coverage", 0);
    }

    private static boolean matches(JsonNode match, JsonNode input) {
        if (match == null) {
            return true;
        }
        Iterator<Map.Entry<String, JsonNode>> fields = match.properties().iterator();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            JsonNode actual = input.get(field.getKey());
            if (field.getKey().equals("window")) {
                if (actual == null || !windowMatches(field.getValue(), actual)) {
                    return false;
                }
            } else if (actual == null
                    || !actual.asString().equals(field.getValue().asString())) {
                return false;
            }
        }
        return true;
    }

    private static boolean windowMatches(JsonNode wanted, JsonNode actual) {
        if (actual.isString()) {
            // The real tools' window is text, such as last:7 or last:7@2026-08-08 (StatsTools).
            Matcher last = LAST_DAYS.matcher(actual.stringValue());
            return !wanted.has("kind")
                    && wanted.has("days")
                    && last.matches()
                    && Integer.parseInt(last.group(1)) == wanted.get("days").intValue();
        }
        if (wanted.has("days")
                && (!actual.has("days")
                        || actual.get("days").intValue() != wanted.get("days").intValue())) {
            return false;
        }
        return !wanted.has("kind")
                || (actual.has("kind")
                        && actual.get("kind")
                                .stringValue()
                                .equals(wanted.get("kind").stringValue()));
    }
}
