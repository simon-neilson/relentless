package app.relentless.coach.support;

import app.relentless.ai.AiTool;
import app.relentless.coach.tools.CoachTool;
import app.relentless.coach.tools.ToolCall;
import app.relentless.coach.tools.ToolResult;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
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
    private static final Pattern RANGE = Pattern.compile("range:(\\d{4}-\\d{2}-\\d{2})\\.\\.(\\d{4}-\\d{2}-\\d{2})");

    /** The day the fixture sets were written for: their data runs to the day before. */
    static final LocalDate WRITTEN_FOR = LocalDate.parse("2026-11-29");

    private static final Pattern DATE = Pattern.compile("\\b\\d{4}-\\d{2}-\\d{2}\\b");

    private final JsonMapper json;
    private final long shiftDays;
    private final AtomicReference<JsonNode> entries = new AtomicReference<>();
    private final List<String> calls = new CopyOnWriteArrayList<>();

    public FixtureTools(JsonMapper json) {
        this(json, null);
    }

    /**
     * Fixtures whose dates move with {@code today}, so the data ends yesterday whenever an eval runs,
     * as it was written to. Null keeps the dates as written, for tests that check them.
     */
    public FixtureTools(JsonMapper json, LocalDate today) {
        this.json = json;
        this.shiftDays = today == null ? 0 : ChronoUnit.DAYS.between(WRITTEN_FOR, today);
        use(STANDARD);
    }

    /** Switches to another fixture set. */
    public void use(String name) {
        try (InputStream in = new ClassPathResource("coach/fixtures/" + name + ".json").getInputStream()) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            entries.set(json.readTree(shiftDays == 0 ? text : shifted(text)));
        } catch (IOException e) {
            throw new UncheckedIOException("No fixture set called " + name, e);
        }
    }

    private String shifted(String text) {
        return DATE.matcher(text)
                .replaceAll(date ->
                        LocalDate.parse(date.group()).plusDays(shiftDays).toString());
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

    /** How many days a text window covers: last:7, range:a..b or week; null for the rest. */
    private static Integer days(String window) {
        Matcher last = LAST_DAYS.matcher(window);
        if (last.matches()) {
            return Integer.parseInt(last.group(1));
        }
        Matcher range = RANGE.matcher(window);
        if (range.matches()) {
            return (int) ChronoUnit.DAYS.between(LocalDate.parse(range.group(1)), LocalDate.parse(range.group(2))) + 1;
        }
        return window.equals("week") || window.startsWith("week:") ? 7 : null;
    }

    private static boolean windowMatches(JsonNode wanted, JsonNode actual) {
        if (actual.isString()) {
            // The real tools' window is text (StatsTools): a fixture's days match a window that long.
            Integer days = days(actual.stringValue());
            return !wanted.has("kind")
                    && wanted.has("days")
                    && days != null
                    && days == wanted.get("days").intValue();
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
