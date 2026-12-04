package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/**
 * Bringing sessions in from another workout app's CSV export (FR-TRN-50), without counting any
 * twice. Every figure is made up.
 */
class WorkoutCsvImportIntegrationTest extends IntegrationTest {

    private static final String URL = "/api/v1/training/history/workout-app";

    private static final String HEADER =
            "Date,Workout Name,Duration,Exercise Name,Set Order,Weight,Reps,Distance,Seconds,Notes,Workout Notes,RPE\n";

    /** Three sessions: one with a rest timer row, a timed plank and a set to failure. */
    private static final String FILE = HEADER
            + "2026-05-04 07:30:00,Morning A,1h 5m,Bench Press (Barbell),W,40,10,0,0,,,\n"
            + "2026-05-04 07:30:00,Morning A,1h 5m,Bench Press (Barbell),1,60,8,0,0,,,8\n"
            + "2026-05-04 07:30:00,Morning A,1h 5m,Bench Press (Barbell),F,60,6,0,0,,,\n"
            + "2026-05-04 07:30:00,Morning A,1h 5m,Bench Press (Barbell),Rest Timer,0,0,0,90,,,\n"
            + "2026-05-04 07:30:00,Morning A,1h 5m,Dragon Crunch,1,0,15,0,0,,,\n"
            + "2026-05-04 07:30:00,Morning A,1h 5m,Plank,1,0,0,0,45,,,\n"
            + "2026-05-06 18:00:00,Evening B,45m,Squat (Barbell),1,80,5,0,0,,,\n"
            + "2026-05-06 18:00:00,Evening B,45m,Squat (Barbell),2,80,5,0,0,,,\n"
            + "2026-05-08 07:00:00,Morning A,50m,Bench Press (Barbell),1,62.5,8,0,0,,,\n";

    @Test
    void aPreviewSaysWhatWouldBeAddedAndWritesNothing() {
        TestUser user = userWithBench();

        JsonNode result = upload(user, FILE, true, null);

        assertThat(result.get("dryRun").booleanValue()).isTrue();
        assertThat(result.get("weightUnit").stringValue()).isEqualTo("KG");
        assertThat(result.get("unitFromFile").booleanValue()).isFalse();
        assertThat(result.get("sessionsInFile").intValue()).isEqualTo(3);
        assertThat(result.get("sessionsAdded").intValue()).isEqualTo(3);
        assertThat(result.get("setsAdded").intValue()).isEqualTo(8);
        assertThat(result.get("first").stringValue()).isEqualTo("2026-05-04");
        assertThat(result.get("last").stringValue()).isEqualTo("2026-05-08");
        assertThat(result.get("duplicateCount").intValue()).isZero();
        Map<String, String> sources = new HashMap<>();
        result.get("exercises")
                .forEach(e ->
                        sources.put(e.get("name").stringValue(), e.get("source").stringValue()));
        assertThat(sources)
                .containsEntry("Bench Press (Barbell)", "EXISTING")
                .containsEntry("Squat (Barbell)", "LIBRARY")
                .containsEntry("Dragon Crunch", "NEW")
                // The starter plank records weight and reps; this one is timed, so it's its own.
                .containsEntry("Plank", "NEW");
        assertThat(result.get("leftOut").get(0).stringValue()).contains("1 row isn't a set");

        assertThat(workouts(user)).isEmpty();
    }

    @Test
    void importingAddsTheSessionsAtTheirTimesOnceAndAgainAddsNothing() {
        TestUser user = userWithBench();

        JsonNode result = upload(user, FILE, false, null);
        assertThat(result.get("dryRun").booleanValue()).isFalse();
        assertThat(result.get("sessionsAdded").intValue()).isEqualTo(3);
        assertThat(result.get("burnsPending").intValue()).isEqualTo(3);

        List<JsonNode> list = workouts(user);
        assertThat(list).hasSize(3);
        JsonNode first = workout(user, list.get(2).get("id").stringValue());
        assertThat(first.get("occurredOn").stringValue()).isEqualTo("2026-05-04");
        assertThat(first.get("name").stringValue()).isEqualTo("Morning A");
        assertThat(Duration.between(
                        Instant.parse(first.get("startedAt").stringValue()),
                        Instant.parse(first.get("endedAt").stringValue())))
                .isEqualTo(Duration.ofMinutes(65));
        JsonNode bench = first.get("exercises").get(0);
        assertThat(bench.get("name").stringValue()).isEqualTo("Flat bench");
        List<String> kinds = new ArrayList<>();
        bench.get("sets").forEach(s -> kinds.add(s.get("kind").stringValue()));
        assertThat(kinds).containsExactly("WARMUP", "WORKING", "WORKING");
        assertThat(bench.get("sets").get(1).get("loadEntered").decimalValue()).isEqualByComparingTo("60");
        assertThat(bench.get("sets").get(1).get("rpe").decimalValue()).isEqualByComparingTo("8");
        // Taken to failure, with no RPE in the file.
        assertThat(bench.get("sets").get(2).get("rpe").decimalValue()).isEqualByComparingTo("10");
        JsonNode plank = first.get("exercises").get(2);
        assertThat(plank.get("sets").get(0).get("durationSeconds").intValue()).isEqualTo(45);

        JsonNode again = upload(user, FILE, false, null);
        assertThat(again.get("sessionsAdded").intValue()).isZero();
        assertThat(again.get("duplicateCount").intValue()).isEqualTo(3);
        again.get("duplicates")
                .forEach(d -> assertThat(d.get("reason").stringValue()).isEqualTo("IN_TRAIN"));
        assertThat(workouts(user)).hasSize(3);
    }

    @Test
    void sessionsAlreadyInTrainOrLoggedAnotherWayAreLeftOut() {
        TestUser user = userWithBench();
        upload(user, HEADER + "2026-05-04 07:30:00,Morning A,1h,Bench Press (Barbell),1,60,8,0,0,,,\n", false, null);
        // Logged by hand that day, with no time.
        assertThat(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "ACTIVITY",
                                        "occurredOn",
                                        "2026-05-10",
                                        "description",
                                        "Weights",
                                        "activity",
                                        Map.of("type", "weights", "durationMin", 60))))))
                .hasStatus(HttpStatus.CREATED);

        String other = HEADER
                // Overlaps the session in Train, under another name.
                + "2026-05-04 08:00:00,Upper,1h,Bench Press (Barbell),1,60,8,0,0,,,\n"
                // Later that day, but most of the same exercises: the same session at another time.
                + "2026-05-04 17:00:00,Upper again,1h,Bench Press (Barbell),1,60,8,0,0,,,\n"
                + "2026-05-10 07:00:00,Upper,1h,Bench Press (Barbell),1,60,8,0,0,,,\n"
                + "2026-05-12 07:00:00,Upper,1h,Bench Press (Barbell),1,60,8,0,0,,,\n";
        JsonNode result = upload(user, other, true, null);

        assertThat(result.get("sessionsAdded").intValue()).isEqualTo(1);
        assertThat(result.get("first").stringValue()).isEqualTo("2026-05-12");
        List<String> reasons = new ArrayList<>();
        result.get("duplicates").forEach(d -> reasons.add(d.get("reason").stringValue()));
        assertThat(reasons).containsExactly("IN_TRAIN", "IN_TRAIN", "LOGGED");
        assertThat(result.get("duplicates").get(0).get("matched").stringValue()).isEqualTo("Morning A");
    }

    @Test
    void poundsAreConvertedExactlyAndKeptAsWritten() {
        TestUser user = userWithBench();
        String csv = HEADER.replace("Weight,", "Weight (lbs),")
                + "2026-05-04 07:30:00,Morning A,1h,Bench Press (Barbell),1,135,8,0,0,,,\n";

        JsonNode result = upload(user, csv, false, "KG");

        assertThat(result.get("weightUnit").stringValue()).isEqualTo("LB");
        assertThat(result.get("unitFromFile").booleanValue()).isTrue();
        JsonNode session = workout(user, workouts(user).getFirst().get("id").stringValue());
        // 135 lb is 61.23497 kg, counted to 0.0001 kg; the set keeps 135 lb as written (FR-TRN-49).
        JsonNode set = session.get("exercises").get(0).get("sets").get(0);
        assertThat(set.get("loadEntered").decimalValue()).isEqualByComparingTo("61.235");
        assertThat(set.get("enteredAmount").decimalValue()).isEqualByComparingTo("135");
        assertThat(set.get("enteredUnit").stringValue()).isEqualTo("LB");
    }

    private TestUser userWithBench() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        TrainingTestSupport.exercise(
                api, user, "Flat bench", "AS_SHOWN", "2.5", "aliases", List.of("Bench Press (Barbell)"));
        return user;
    }

    private JsonNode upload(TestUser user, String csv, boolean dryRun, String weightUnit) {
        MvcTestResult result = mvc.post()
                .uri(URL + "?dryRun=" + dryRun + (weightUnit == null ? "" : "&weightUnit=" + weightUnit))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken())
                .multipart()
                .file(new MockMultipartFile("file", "workouts.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                .exchange();
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private List<JsonNode> workouts(TestUser user) {
        List<JsonNode> out = new ArrayList<>();
        api.body(api.get("/api/v1/workouts", user.accessToken()))
                .get("workouts")
                .forEach(out::add);
        return out;
    }

    private JsonNode workout(TestUser user, String id) {
        return api.body(api.get("/api/v1/workouts/" + id, user.accessToken()));
    }
}
