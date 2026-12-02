package app.relentless.training;

import static app.relentless.training.SessionLog.s;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.StringNode;

/**
 * A characterization test for the session overview (FR-TRN-07 to FR-TRN-15, FR-TRN-40): every field
 * of every overview a varied scenario returns, compared with a committed snapshot. It pins the whole
 * response, so a refactor of how the overview is built can't change it unnoticed.
 *
 * <p>Ids become {@code id-1}, {@code id-2}... in the order they're first seen (so references between
 * fields still match), and times and dates become placeholders, since the scenario runs relative to
 * now. When the overview changes on purpose, regenerate the snapshot with {@value #REGENERATE}.
 * Made-up names and figures.
 */
class WorkoutOverviewSnapshotIntegrationTest extends IntegrationTest {

    static final String REGENERATE = "./mvnw test -Dtest=WorkoutOverviewSnapshotIntegrationTest -Dsnapshot.update=true";

    private static final Path SNAPSHOT = Path.of("src/test/resources/training/workout-overview-snapshot.json");

    /** What the code produces now, kept after every run so it can be diffed against the snapshot. */
    private static final Path ACTUAL = Path.of("target/workout-overview-snapshot.json");

    private static final Pattern UUID_TEXT =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Pattern INSTANT_TEXT = Pattern.compile("\\d{4}-\\d{2}-\\d{2}T[0-9:.]+Z");
    private static final Pattern DATE_TEXT = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);

    @Test
    void everyOverviewInTheScenarioMatchesTheSnapshot() throws IOException {
        Map<String, JsonNode> steps = new LinkedHashMap<>();
        TrainingFixture f = TrainingFixture.library(api);
        JsonNode block = f.createBlock("Block 4");
        String push = block.get("sessions").get(0).get("id").stringValue();
        String pull = block.get("sessions").get(1).get("id").stringValue();
        SessionLog log = new SessionLog(f);

        // Two finished weeks, so week 3 has last time, pace, learned steps and a previous session.
        steps.put(
                "push week 1 finished",
                log.session(push, 1, now.minus(Duration.ofDays(14)), LiveSessionIntegrationTest.PUSH_WEEK_1));
        steps.put(
                "push week 2 finished",
                log.session(push, 2, now.minus(Duration.ofDays(7)), LiveSessionIntegrationTest.PUSH_WEEK_2));

        // Week 3: a warm-up, working sets, a drop set past the plan, a swap, an unplanned exercise,
        // an edited and a deleted set, then finished.
        JsonNode live = log.start(push, 3, now.minus(Duration.ofMinutes(60)));
        String id = live.get("id").stringValue();
        steps.put("push week 3 started", live);
        live = log.set(live, 0, 1, s("40", 10), Map.of("kind", "WARMUP"));
        steps.put("warm-up", live);
        live = log.set(live, 0, 2, s("98.2", 8), Map.of("rpe", 8, "restSecondsActual", 120));
        live = log.set(live, 0, 3, s("88.2", 7));
        steps.put("two working sets", live);
        live = log.set(live, 0, 6, s("60", 12), Map.of("kind", "DROP"));
        steps.put("drop set past the plan", live);
        live = log.set(live, 1, 1, s("45", 6));
        live = log.set(live, 1, 2, s("40", 9));
        steps.put("incline", live);
        String flies = live.get("exercises").get(2).get("id").stringValue();
        live = api.body(api.patch(
                "/api/v1/workouts/" + id + "/exercises/" + flies,
                f.user.accessToken(),
                Map.of("exerciseId", f.id("Machine decline press"), "plannedSets", 2)));
        steps.put("swapped", live);
        live = api.body(api.post(
                "/api/v1/workouts/" + id + "/exercises",
                f.user.accessToken(),
                Map.of("exerciseId", f.id("Leg press"), "sets", 2, "ord", 1)));
        steps.put("added", live);
        String edited =
                live.get("exercises").get(0).get("sets").get(2).get("id").stringValue();
        live = api.body(api.patch("/api/v1/sets/" + edited, f.user.accessToken(), Map.of("reps", 9)));
        steps.put("edited", live);
        String deleted =
                live.get("exercises").get(0).get("sets").get(1).get("id").stringValue();
        live = api.body(api.delete("/api/v1/sets/" + deleted, f.user.accessToken(), null));
        steps.put("deleted", live);
        steps.put("push week 3 finished", log.finish(live, now.minus(Duration.ofMinutes(5))));

        // Pull: bodyweight-minus pull-ups, with the bodyweight given.
        JsonNode pulling = log.start(pull, 1, now.minus(Duration.ofMinutes(20)));
        pulling = log.set(pulling, 0, 1, s("60", 8));
        pulling = log.set(pulling, 2, 1, s("30", 8), Map.of("bodyweightKg", 80));
        steps.put("pull with bodyweight", pulling);
        steps.put("pull finished", log.finish(pulling, now.minus(Duration.ofMinutes(3))));

        // A session of its own mixing a weighted and a timed exercise.
        String press = TrainingTestSupport.exercise(api, f.user, "Glide press", "AS_SHOWN", "2.5")
                .get("id")
                .stringValue();
        String hold = timedExercise(f, "Still hold");
        var started = api.post(
                "/api/v1/workouts",
                f.user.accessToken(),
                Map.of(
                        "id",
                        UUID.randomUUID().toString(),
                        "name",
                        "Mixed",
                        "startedAt",
                        now.minus(Duration.ofMinutes(2)).toString()));
        assertThat(started).hasStatus(HttpStatus.CREATED);
        String mixed = api.body(started).get("id").stringValue();
        api.post(
                "/api/v1/workouts/" + mixed + "/exercises",
                f.user.accessToken(),
                Map.of("exerciseId", press, "sets", 2));
        JsonNode mixing = api.body(api.post(
                "/api/v1/workouts/" + mixed + "/exercises",
                f.user.accessToken(),
                Map.of("exerciseId", hold, "sets", 1)));
        mixing = logSet(f, mixing, 0, 1, Map.of("loadEntered", 40, "reps", 8));
        mixing = logSet(f, mixing, 1, 1, Map.of("durationSeconds", 45));
        steps.put("mixed", mixing);
        steps.put("mixed finished", log.finish(mixing, now.minus(Duration.ofMinutes(1))));

        ObjectNode all = JsonNodeFactory.instance.objectNode();
        Map<String, String> ids = new HashMap<>();
        steps.forEach((name, view) -> all.set(name, normalized(view, ids)));
        String actual = json.writer().withDefaultPrettyPrinter().writeValueAsString(all) + "\n";

        Files.createDirectories(ACTUAL.getParent());
        Files.writeString(ACTUAL, actual, StandardCharsets.UTF_8);
        if (Boolean.getBoolean("snapshot.update") || !Files.exists(SNAPSHOT)) {
            Files.createDirectories(SNAPSHOT.getParent());
            Files.writeString(SNAPSHOT, actual, StandardCharsets.UTF_8);
        }
        String expected = Files.readString(SNAPSHOT, StandardCharsets.UTF_8).replace("\r\n", "\n");
        assertThat(actual)
                .withFailMessage(
                        "The session overview changed. If that's intended, regenerate the snapshot from backend/:%n%n    %s",
                        REGENERATE)
                .isEqualTo(expected);
    }

    private String timedExercise(TrainingFixture f, String name) {
        var result = api.post(
                "/api/v1/exercises",
                f.user.accessToken(),
                Map.of(
                        "name",
                        name,
                        "equipment",
                        "OTHER",
                        "weightRule",
                        "AS_SHOWN",
                        "weightStep",
                        1,
                        "records",
                        List.of("TIME")));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result).get("id").stringValue();
    }

    private JsonNode logSet(TrainingFixture f, JsonNode workout, int exercise, int setNo, Map<String, Object> figures) {
        Map<String, Object> body = new HashMap<>(figures);
        body.put("id", UUID.randomUUID().toString());
        body.put(
                "workoutExerciseId",
                workout.get("exercises").get(exercise).get("id").stringValue());
        body.put("setNo", setNo);
        var result =
                api.post("/api/v1/workouts/" + workout.get("id").stringValue() + "/sets", f.user.accessToken(), body);
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    /**
     * A summary's records are sorted only by kind, so records of one kind come in no set order; they're
     * put in order of kind, exercise and value here, before their ids are numbered.
     */
    private static JsonNode inOrder(String key, JsonNode value) {
        if (!key.equals("records")
                || !value.isArray()
                || value.isEmpty()
                || !value.get(0).isObject()) {
            return value;
        }
        List<JsonNode> records = new ArrayList<>();
        value.forEach(records::add);
        records.sort(Comparator.comparing((JsonNode r) -> r.get("kind").stringValue())
                .thenComparing(r -> r.path("exerciseName").asString(""))
                .thenComparing(r -> r.path("value").asString("")));
        ArrayNode sorted = JsonNodeFactory.instance.arrayNode();
        records.forEach(sorted::add);
        return sorted;
    }

    /** The view with ids numbered by first sight, and times and dates as placeholders. */
    private static JsonNode normalized(JsonNode node, Map<String, String> ids) {
        if (node.isObject()) {
            ObjectNode copy = JsonNodeFactory.instance.objectNode();
            node.properties().forEach(p -> copy.set(p.getKey(), normalized(inOrder(p.getKey(), p.getValue()), ids)));
            return copy;
        }
        if (node.isArray()) {
            ArrayNode copy = JsonNodeFactory.instance.arrayNode();
            node.forEach(element -> copy.add(normalized(element, ids)));
            return copy;
        }
        if (node.isString()) {
            String text = node.stringValue();
            if (UUID_TEXT.matcher(text).matches()) {
                return StringNode.valueOf(ids.computeIfAbsent(text, k -> "id-" + (ids.size() + 1)));
            }
            if (INSTANT_TEXT.matcher(text).matches()) {
                return StringNode.valueOf("<instant>");
            }
            if (DATE_TEXT.matcher(text).matches()) {
                return StringNode.valueOf("<date>");
            }
        }
        return node;
    }
}
