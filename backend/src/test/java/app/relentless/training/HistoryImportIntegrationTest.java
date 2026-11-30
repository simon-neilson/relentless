package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Past training loads from a file (FR-TRN-26): its exercises are matched to the library or added,
 * its blocks go in finished, and its sessions go in on their days, an hour long, with every set.
 * Figures are made up.
 */
class HistoryImportIntegrationTest extends IntegrationTest {

    private static final String URL = "/api/v1/training/history/import";

    @Test
    void aDryRunSaysWhatWouldBeAddedAndWritesNothing() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        TrainingTestSupport.exercise(api, user, "Iso row", "AS_SHOWN", "2.5", "aliases", List.of("iso lateral row"));

        JsonNode result = api.body(api.post(URL + "?dryRun=true", user.accessToken(), file(null)));

        assertThat(result.get("dryRun").booleanValue()).isTrue();
        Map<String, String> sources = new HashMap<>();
        result.get("exercises")
                .forEach(e ->
                        sources.put(e.get("name").stringValue(), e.get("source").stringValue()));
        assertThat(sources)
                .containsEntry("Machine Row", "EXISTING")
                .containsEntry("Leg Press", "LIBRARY")
                .containsEntry("Pull-Up", "LIBRARY")
                .containsEntry("Dragon Crunch", "NEW");
        assertThat(result.get("blocks").get(0).get("outcome").stringValue()).isEqualTo("ADDED");
        assertThat(result.get("sessionsAdded").intValue()).isEqualTo(3);
        assertThat(result.get("setsAdded").intValue()).isEqualTo(8);

        assertThat(api.body(api.get("/api/v1/blocks", user.accessToken()))
                        .get("blocks")
                        .size())
                .isZero();
        assertThat(api.body(api.get("/api/v1/workouts", user.accessToken()))
                        .get("workouts")
                        .size())
                .isZero();
    }

    @Test
    void loadingAddsFinishedBlocksAndHourLongSessionsOnTheirDaysOnce() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        TrainingTestSupport.exercise(api, user, "Iso row", "AS_SHOWN", "2.5", "aliases", List.of("iso lateral row"));

        JsonNode result = api.body(api.post(URL + "?dryRun=false", user.accessToken(), file(null)));
        assertThat(result.get("dryRun").booleanValue()).isFalse();
        assertThat(result.get("sessionsAdded").intValue()).isEqualTo(3);
        assertThat(result.get("burnsPending").intValue()).isEqualTo(3);

        JsonNode block = api.body(api.get("/api/v1/blocks", user.accessToken()))
                .get("blocks")
                .get(0);
        assertThat(block.get("name").stringValue()).isEqualTo("2026.1");
        assertThat(block.get("status").stringValue()).isEqualTo("COMPLETED");
        assertThat(block.get("startDate").stringValue()).isEqualTo("2026-03-02");

        JsonNode list =
                api.body(api.get("/api/v1/workouts", user.accessToken())).get("workouts");
        assertThat(list.size()).isEqualTo(3);
        // Newest first; two on the same day follow one another.
        JsonNode second = workout(user, list.get(0).get("id").stringValue());
        JsonNode first = workout(user, list.get(1).get("id").stringValue());
        JsonNode earliest = workout(user, list.get(2).get("id").stringValue());
        assertThat(earliest.get("occurredOn").stringValue()).isEqualTo("2026-03-02");
        assertThat(first.get("occurredOn").stringValue()).isEqualTo("2026-03-09");
        assertThat(second.get("occurredOn").stringValue()).isEqualTo("2026-03-09");
        Instant firstStart = Instant.parse(first.get("startedAt").stringValue());
        assertThat(Duration.between(
                        firstStart, Instant.parse(first.get("endedAt").stringValue())))
                .isEqualTo(Duration.ofHours(1));
        assertThat(Instant.parse(second.get("startedAt").stringValue()))
                .isEqualTo(firstStart.plus(Duration.ofMinutes(75)));
        assertThat(first.get("weekNo").intValue()).isEqualTo(2);
        // Week 2's Pull follows week 1's.
        assertThat(first.get("previousSessionId").stringValue())
                .isEqualTo(earliest.get("id").stringValue());
        // 100 kg x 10 + 100 kg x 8 on the row; the pull-ups count bodyweight with nothing added.
        assertThat(earliest.get("volume").decimalValue()).isEqualByComparingTo("2250");

        JsonNode again = api.body(api.post(URL + "?dryRun=false", user.accessToken(), file(null)));
        assertThat(again.get("blocks").get(0).get("outcome").stringValue()).isEqualTo("ALREADY_THERE");
        assertThat(again.get("sessionsAdded").intValue()).isZero();
        assertThat(api.body(api.get("/api/v1/workouts", user.accessToken()))
                        .get("workouts")
                        .size())
                .isEqualTo(3);
    }

    @Test
    void sessionsLoggedInAFewMinutesCanBeGivenAnHour() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = f.createBlock("Block 4").get("sessions").get(0).get("id").stringValue();
        SessionLog log = new SessionLog(f);
        Instant start = Instant.parse("2026-11-20T07:00:00Z");
        JsonNode quick = log.start(push, 1, start);
        log.set(
                quick,
                0,
                1,
                SessionLog.s("80", 8),
                Map.of("completedAt", start.plusSeconds(60).toString()));
        log.set(
                quick,
                0,
                2,
                SessionLog.s("80", 8),
                Map.of("completedAt", start.plusSeconds(120).toString()));
        assertThat(api.post(
                        "/api/v1/workouts/" + quick.get("id").stringValue() + "/finish",
                        f.user.accessToken(),
                        Map.of("endedAt", start.plusSeconds(180).toString())))
                .hasStatusOk();

        Map<String, Object> body = new HashMap<>();
        body.put("exercises", List.of(Map.of("name", "Leg Press", "catalogKey", "leg_press")));
        body.put("blocks", List.of());
        body.put("lengthen", Map.of("from", "2026-11-19", "to", "2026-11-28"));
        JsonNode dry = api.body(api.post(URL, f.user.accessToken(), body));
        assertThat(dry.get("dryRun").booleanValue()).isTrue();
        assertThat(dry.get("lengthened").intValue()).isEqualTo(1);

        assertThat(api.post(URL + "?dryRun=false", f.user.accessToken(), body)).hasStatusOk();
        JsonNode after = workout(f.user, quick.get("id").stringValue());
        assertThat(after.get("startedAt").stringValue()).isEqualTo("2026-11-20T07:00:00Z");
        assertThat(after.get("endedAt").stringValue()).isEqualTo("2026-11-20T08:00:00Z");
        JsonNode entry = api.body(api.get(
                "/api/v1/entries/" + after.get("summary").get("activityEntryId").stringValue(), f.user.accessToken()));
        assertThat(entry.get("activity").get("durationMin").intValue()).isEqualTo(60);
    }

    @Test
    void aFileThatNamesAnExerciseItDoesntListIsTurnedAway() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        Map<String, Object> body = file(null);
        body.put("exercises", List.of(Map.of("name", "Leg Press", "catalogKey", "leg_press")));
        assertThat(api.post(URL, user.accessToken(), body)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    /** One block of two sessions, three done: Pull in weeks 1 and 2, and Legs in week 2 on the same day. */
    private static Map<String, Object> file(String startTime) {
        Map<String, Object> body = new HashMap<>();
        body.put(
                "exercises",
                List.of(
                        Map.of(
                                "name",
                                "Machine Row",
                                "catalogKey",
                                "machine_row",
                                "aliases",
                                List.of("iso lateral row")),
                        Map.of("name", "Pull-Up", "catalogKey", "pull_up"),
                        Map.of("name", "Leg Press", "catalogKey", "leg_press"),
                        Map.of("name", "Dragon Crunch")));
        Map<String, Object> pull = Map.of(
                "name",
                "Pull",
                "exercises",
                List.of(
                        Map.of("exercise", "Machine Row", "sets", 2, "repMin", 8, "repMax", 10, "restSeconds", 90),
                        Map.of("exercise", "Pull-Up", "sets", 1, "repMin", 5, "repMax", 5)));
        Map<String, Object> legs = Map.of(
                "name",
                "Legs",
                "exercises",
                List.of(
                        Map.of("exercise", "Leg Press", "sets", 2, "repMin", 10, "repMax", 12),
                        Map.of("exercise", "Dragon Crunch", "sets", 1, "repMin", 10, "repMax", 10)));
        List<Map<String, Object>> workouts = List.of(
                workout(
                        "2026-03-02",
                        1,
                        "Pull",
                        List.of(sets("Machine Row", "100", 10, "100", 8), sets("Pull-Up", "90", 5))),
                workout("2026-03-09", 2, "Pull", List.of(sets("Machine Row", "102.5", 10, "102.5", 8))),
                workout(
                        "2026-03-09",
                        2,
                        "Legs",
                        List.of(sets("Leg Press", "200", 12, "200", 10), sets("Dragon Crunch", "0", 10))));
        body.put(
                "blocks",
                List.of(Map.of("name", "2026.1", "weeks", 4, "sessions", List.of(pull, legs), "workouts", workouts)));
        if (startTime != null) {
            body.put("startTime", startTime);
        }
        return body;
    }

    private static Map<String, Object> workout(String date, int week, String session, List<Object> exercises) {
        Map<String, Object> w = new HashMap<>();
        w.put("date", date);
        w.put("week", week);
        w.put("session", session);
        w.put("bodyweightKg", 90);
        w.put("exercises", exercises);
        return w;
    }

    private static Object sets(String exercise, Object... loadsAndReps) {
        List<Map<String, Object>> sets = new java.util.ArrayList<>();
        for (int i = 0; i + 1 < loadsAndReps.length; i += 2) {
            sets.add(Map.of("load", loadsAndReps[i], "reps", loadsAndReps[i + 1]));
        }
        return Map.of("exercise", exercise, "sets", sets);
    }

    private JsonNode workout(TestUser user, String id) {
        return api.body(api.get("/api/v1/workouts/" + id, user.accessToken()));
    }
}
