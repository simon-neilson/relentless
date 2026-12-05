package app.relentless.fixtures;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.TestApi;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.StringNode;

/**
 * Records what the real API answers, for the phone's test fakes (mobile/test/fixtures/api/), so
 * the fakes are built from the API rather than typed by hand and can't drift from it.
 *
 * <p>Each scenario is a list of exchanges: the request (method, path, body) and the status and body
 * that came back. Before it's compared or written, a scenario is made to read the same on every
 * run: ids become {@code 00000000-0000-4000-8000-000000000001} and so on, in the order first seen
 * (so references between requests and responses still match), and so do keys the server makes at
 * random ({@code own_000000000001}); dates and times within two years of
 * the recording move by whole days so the day it was recorded reads as {@link #ANCHOR}; a time the database stamped (with seconds, unlike
 * the fixed clock's) reads as {@link #ANCHOR_NOW}; and the account's email reads as {@link #EMAIL}.
 *
 * <p>Without {@code -Dfixtures.update=true}, a scenario that no longer matches its file fails, and
 * what the API answers now is left in target/api-fixtures/ to compare. {@code
 * tool/record_api_fixtures.sh} rewrites the files.
 */
public final class ApiRecorder {

    public static final String REGENERATE = "tool/record_api_fixtures.sh";

    /** The day a recording reads as having been made on, and the time the fixed clock reads. */
    public static final LocalDate ANCHOR = LocalDate.of(2026, 11, 29);

    static final Instant ANCHOR_NOW =
            ANCHOR.atTime(PhoneFixturesIntegrationTest.CLOCK_TIME).toInstant(ZoneOffset.UTC);

    static final String EMAIL = "someone@example.test";

    /** Dates this close to the day of the recording move with it; others, such as a birthday, stay. */
    private static final int RECENT_DAYS = 730;

    private static final Path FIXTURES = Path.of("../mobile/test/fixtures/api");
    private static final Path ACTUAL = Path.of("target/api-fixtures");

    private static final Pattern UUID_TEXT =
            Pattern.compile("\\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\b");
    /** Keys the server makes at random for things a person adds, such as {@code own_3f2a9c0d1b7e}. */
    private static final Pattern RANDOM_KEY = Pattern.compile("\\bown_[0-9a-f]{12}\\b");

    private static final Pattern TIME_TEXT =
            Pattern.compile("\\b\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?(Z|[+-]\\d{2}:\\d{2})");
    private static final Pattern DATE_TEXT = Pattern.compile("\\b\\d{4}-\\d{2}-\\d{2}\\b(?!T)");

    private final TestApi api;
    private final JsonMapper json;
    private final String accessToken;
    private final String email;
    private final LocalDate recordedOn;
    private final long dayShift;
    private final ArrayNode exchanges = JsonNodeFactory.instance.arrayNode();

    public ApiRecorder(TestApi api, JsonMapper json, TestApi.TestUser user, LocalDate recordedOn) {
        this.api = api;
        this.json = json;
        this.accessToken = user.accessToken();
        this.email = user.email();
        this.recordedOn = recordedOn;
        this.dayShift = ChronoUnit.DAYS.between(recordedOn, ANCHOR);
    }

    public JsonNode get(String path) {
        return exchange(HttpMethod.GET, path, null);
    }

    public JsonNode post(String path, Object body) {
        return exchange(HttpMethod.POST, path, body);
    }

    public JsonNode put(String path, Object body) {
        return exchange(HttpMethod.PUT, path, body);
    }

    public JsonNode patch(String path, Object body) {
        return exchange(HttpMethod.PATCH, path, body);
    }

    public JsonNode delete(String path) {
        return exchange(HttpMethod.DELETE, path, null);
    }

    /** Sends a request, records it and what came back, and returns the body (null when empty). */
    public JsonNode exchange(HttpMethod method, String path, Object body) {
        MvcTestResult result = switch (method.name()) {
            case "GET" -> api.get(path, accessToken);
            case "POST" -> api.post(path, accessToken, body);
            case "PUT" -> api.put(path, accessToken, body);
            case "PATCH" -> api.patch(path, accessToken, body);
            case "DELETE" -> api.delete(path, accessToken, body);
            default -> throw new IllegalArgumentException(method.name());
        };
        String text = api.text(result);
        JsonNode response = text.isBlank() ? null : json.readTree(text);
        ObjectNode exchange = exchanges.addObject();
        exchange.put("method", method.name());
        exchange.put("path", path);
        // Sorted, since a test builds request bodies from maps of no set order.
        exchange.set("body", body == null ? null : sorted(json.valueToTree(body)));
        exchange.put("status", result.getResponse().getStatus());
        exchange.set("response", response);
        return response;
    }

    /** Compares the scenario with mobile/test/fixtures/api/{name}.json, or writes it when updating. */
    public void finish(String name, String about) throws IOException {
        ObjectNode scenario = JsonNodeFactory.instance.objectNode();
        scenario.put("about", about);
        scenario.put("regenerate", REGENERATE);
        scenario.set("exchanges", normalized(exchanges));
        String text = json.writerWithDefaultPrettyPrinter().writeValueAsString(scenario) + "\n";

        Path file = FIXTURES.resolve(name + ".json");
        Files.createDirectories(ACTUAL);
        Files.writeString(ACTUAL.resolve(name + ".json"), text, StandardCharsets.UTF_8);
        if (Boolean.getBoolean("fixtures.update") || !Files.exists(file)) {
            Files.createDirectories(FIXTURES);
            Files.writeString(file, text, StandardCharsets.UTF_8);
            return;
        }
        assertThat(text)
                .as(
                        "The API no longer answers as mobile/test/fixtures/api/%s.json recorded, so the phone's fakes"
                                + " are out of date. Run %s, then fix the phone tests that fail. What it answers now is in"
                                + " backend/target/api-fixtures/%s.json.",
                        name, REGENERATE, name)
                .isEqualTo(Files.readString(file, StandardCharsets.UTF_8));
    }

    private JsonNode normalized(JsonNode node) {
        Map<String, String> ids = new HashMap<>();
        return rewrite(node, text -> normalized(text, ids));
    }

    private String normalized(String text, Map<String, String> ids) {
        String out = text.replace(email, EMAIL);
        out = replace(
                UUID_TEXT,
                out,
                id -> ids.computeIfAbsent(id, unused -> "00000000-0000-4000-8000-%012d".formatted(ids.size() + 1)));
        out = replace(
                RANDOM_KEY,
                out,
                key -> ids.computeIfAbsent(
                        key,
                        unused -> "own_%012d"
                                .formatted(ids.keySet().stream()
                                                .filter(k -> k.startsWith("own_"))
                                                .count()
                                        + 1)));
        out = replace(TIME_TEXT, out, this::shiftedTime);
        return replace(DATE_TEXT, out, this::shiftedDate);
    }

    /** Whether a date is about the time of the recording, rather than, say, a date of birth. */
    private boolean recent(LocalDate date) {
        return Math.abs(ChronoUnit.DAYS.between(recordedOn, date)) <= RECENT_DAYS;
    }

    private String shiftedDate(String text) {
        LocalDate date = LocalDate.parse(text);
        return recent(date) ? date.plusDays(dayShift).toString() : text;
    }

    private String shiftedTime(String text) {
        OffsetDateTime time = OffsetDateTime.parse(text);
        if (!recent(time.toLocalDate())) {
            return text;
        }
        if (time.getSecond() != 0 || time.getNano() != 0) {
            // Stamped by the database's clock, which isn't fixed.
            return text.endsWith("Z")
                    ? ANCHOR_NOW.toString()
                    : ANCHOR_NOW.atOffset(time.getOffset()).toString();
        }
        OffsetDateTime shifted = time.plusDays(dayShift);
        return text.endsWith("Z")
                ? shifted.toInstant().toString()
                : shifted.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    private static String replace(Pattern pattern, String text, Function<String, String> with) {
        Matcher matcher = pattern.matcher(text);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(out, Matcher.quoteReplacement(with.apply(matcher.group())));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static JsonNode sorted(JsonNode node) {
        if (node.isArray()) {
            ArrayNode out = JsonNodeFactory.instance.arrayNode();
            node.forEach(item -> out.add(sorted(item)));
            return out;
        }
        if (node.isObject()) {
            ObjectNode out = JsonNodeFactory.instance.objectNode();
            new TreeMap<>(node.propertyStream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)))
                    .forEach((key, value) -> out.set(key, sorted(value)));
            return out;
        }
        return node;
    }

    /** A copy of the tree with every string (and field name) passed through {@code with}. */
    private static JsonNode rewrite(JsonNode node, Function<String, String> with) {
        if (node == null || node.isNull()) {
            return node;
        }
        if (node.isString()) {
            return StringNode.valueOf(with.apply(node.stringValue()));
        }
        if (node.isArray()) {
            ArrayNode out = JsonNodeFactory.instance.arrayNode();
            node.forEach(item -> out.add(rewrite(item, with)));
            return out;
        }
        if (node.isObject()) {
            ObjectNode out = JsonNodeFactory.instance.objectNode();
            Map<String, JsonNode> fields = new LinkedHashMap<>();
            for (Map.Entry<String, JsonNode> field : node.properties()) {
                fields.put(with.apply(field.getKey()), rewrite(field.getValue(), with));
            }
            fields.forEach(out::set);
            return out;
        }
        return node;
    }

    static List<Map<String, Object>> grantAll(JsonNode consents) {
        return StreamSupport.stream(consents.get("consents").spliterator(), false)
                .map(c -> Map.<String, Object>of(
                        "kind", c.get("kind").stringValue(),
                        "action", "GRANT",
                        "version", c.get("currentVersion").intValue()))
                .toList();
    }
}
