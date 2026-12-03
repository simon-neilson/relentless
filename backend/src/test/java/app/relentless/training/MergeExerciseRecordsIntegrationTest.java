package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Merging a duplicate works the records out again over both exercises' sets (FR-TRN-02,
 * FR-TRN-13): a record the duplicate held against itself alone stops standing when the kept
 * exercise had done better, and no record is left on the duplicate. Made-up names and figures.
 */
class MergeExerciseRecordsIntegrationTest extends IntegrationTest {

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);

    @Test
    void recordsAreWorkedOutAgainOverTheCombinedHistory() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        String keep = TrainingTestSupport.exercise(api, user, "Slope press", "AS_SHOWN", "2.5")
                .get("id")
                .stringValue();
        String duplicate = TrainingTestSupport.exercise(api, user, "Press slope", "AS_SHOWN", "2.5")
                .get("id")
                .stringValue();

        session(user, keep, 100, now.minus(Duration.ofDays(3)));
        session(user, duplicate, 80, now.minus(Duration.ofDays(2)));
        String last = session(user, duplicate, 90, now.minus(Duration.ofDays(1)));

        // The same words in another order are offered as likely the same exercise.
        JsonNode groups = api.body(api.get("/api/v1/exercises/duplicates", user.accessToken()))
                .get("groups");
        assertThat(groups.size()).isEqualTo(1);
        assertThat(groups.get(0)
                        .get("exercises")
                        .valueStream()
                        .map(e -> e.get("id").stringValue()))
                .containsExactlyInAnyOrder(keep, duplicate);

        // Against itself alone, the duplicate's 90 kg is its heaviest.
        assertThat(kinds(user, last, duplicate)).contains("HEAVIEST_LOAD");

        assertThat(api.post("/api/v1/exercises/" + duplicate + "/merge", user.accessToken(), Map.of("intoId", keep)))
                .hasStatusOk();

        // Against both, 100 kg came first, so 90 kg is no heaviest load, and nothing is left on
        // the duplicate.
        assertThat(kinds(user, last, keep)).doesNotContain("HEAVIEST_LOAD");
        assertThat(kinds(user, last, duplicate)).isEmpty();
        assertThat(api.body(api.get("/api/v1/exercises/duplicates", user.accessToken()))
                        .get("groups")
                        .isEmpty())
                .isTrue();
    }

    private List<String> kinds(TestUser user, String workout, String exercise) {
        JsonNode view = api.body(api.get("/api/v1/workouts/" + workout, user.accessToken()));
        return view.get("summary")
                .get("records")
                .valueStream()
                .filter(r -> r.hasNonNull("exerciseId")
                        && r.get("exerciseId").stringValue().equals(exercise))
                .map(r -> r.get("kind").stringValue())
                .toList();
    }

    private String session(TestUser user, String exercise, int load, Instant at) {
        var started = api.post(
                "/api/v1/workouts",
                user.accessToken(),
                Map.of("id", UUID.randomUUID().toString(), "name", "Press day", "startedAt", at.toString()));
        assertThat(started).hasStatus(HttpStatus.CREATED);
        String id = api.body(started).get("id").stringValue();
        JsonNode workout = api.body(api.post(
                "/api/v1/workouts/" + id + "/exercises",
                user.accessToken(),
                Map.of("exerciseId", exercise, "sets", 1)));
        String entry = workout.get("exercises").get(0).get("id").stringValue();
        assertThat(api.post(
                        "/api/v1/workouts/" + id + "/sets",
                        user.accessToken(),
                        Map.of(
                                "id",
                                UUID.randomUUID().toString(),
                                "workoutExerciseId",
                                entry,
                                "setNo",
                                1,
                                "loadEntered",
                                load,
                                "reps",
                                5)))
                .hasStatusOk();
        assertThat(api.post(
                        "/api/v1/workouts/" + id + "/finish",
                        user.accessToken(),
                        Map.of("endedAt", at.plus(Duration.ofMinutes(45)).toString())))
                .hasStatusOk();
        return id;
    }
}
