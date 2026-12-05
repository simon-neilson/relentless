package app.relentless.training;

import static app.relentless.training.SessionLog.s;

import app.relentless.fixtures.ApiRecorder;
import app.relentless.fixtures.PhoneFixturesIntegrationTest;
import app.relentless.support.IntegrationTest;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Records the training answers the phone's test fakes are built from (mobile/test/fixtures/api/,
 * see {@link ApiRecorder}): the design canvas's block, done in weeks 1 and 2, then Push in week 3
 * started and its first two sets logged and one corrected (FR-TRN-07 to FR-TRN-15). Made-up figures.
 */
class TrainingPhoneFixturesIntegrationTest extends IntegrationTest {

    @BeforeEach
    void stopTheClock() {
        clock.pin(PhoneFixturesIntegrationTest.pinnedAt());
    }

    @Test
    void training() throws IOException {
        TrainingFixture f = TrainingFixture.library(api);
        JsonNode sessions = f.createBlock("Block 4").get("sessions");
        String push = sessions.get(0).get("id").stringValue();
        Instant now = clock.instant();
        SessionLog log = new SessionLog(f);
        // Weeks 1 and 2 done, every session, so Push in week 3 is next.
        for (int week = 1; week <= 2; week++) {
            Instant weekStart = now.minus(Duration.ofDays(21 - 7L * week));
            log.session(
                    push,
                    week,
                    weekStart,
                    week == 1 ? LiveSessionIntegrationTest.PUSH_WEEK_1 : LiveSessionIntegrationTest.PUSH_WEEK_2);
            List<String> names = List.copyOf(TrainingFixture.SESSIONS.keySet());
            for (int i = 1; i < names.size(); i++) {
                JsonNode done =
                        log.start(sessions.get(i).get("id").stringValue(), week, weekStart.plus(Duration.ofDays(i)));
                List<TrainingFixture.Item> items = TrainingFixture.SESSIONS.get(names.get(i));
                for (int e = 0; e < items.size(); e++) {
                    TrainingFixture.Item item = items.get(e);
                    // A made-up body weight, which assisted exercises need.
                    Map<String, Object> extra =
                            item.rule().equals("BODYWEIGHT_MINUS") ? Map.of("bodyweightKg", 80) : Map.of();
                    for (int n = 1; n <= item.sets(); n++) {
                        done = log.set(done, e, n, s("20", item.repMin()), extra);
                    }
                }
                log.finish(done, weekStart.plus(Duration.ofDays(i)).plus(Duration.ofMinutes(50)));
            }
        }

        ApiRecorder r = new ApiRecorder(api, json, f.user, PhoneFixturesIntegrationTest.TODAY);
        r.get("/api/v1/training/next");
        r.get("/api/v1/training/preview?sessionTemplateId=" + push + "&weekNo=3");
        JsonNode live = r.post(
                "/api/v1/workouts",
                Map.of(
                        "id",
                        UUID.randomUUID().toString(),
                        "sessionTemplateId",
                        push,
                        "weekNo",
                        3,
                        "startedAt",
                        now.minus(Duration.ofMinutes(48)).toString()));
        String workout = "/api/v1/workouts/" + live.get("id").stringValue();
        String bench = live.get("exercises").get(0).get("id").stringValue();

        // Bench: one more rep than last week on each of the first two sets, the second after a
        // longer rest (FR-TRN-27).
        live = r.post(workout + "/sets", set(bench, 1, s("98.2", 8), now.minus(Duration.ofMinutes(40)), null));
        live = r.post(workout + "/sets", set(bench, 2, s("88.2", 7), now.minus(Duration.ofMinutes(36)), 120));
        String second =
                live.get("exercises").get(0).get("sets").get(1).get("id").stringValue();
        // A set corrected: its effort added (FR-TRN-08, FR-TRN-12).
        r.patch("/api/v1/sets/" + second, Map.of("kind", "WORKING", "loadEntered", "88.2", "reps", 7, "rpe", 8));
        r.get(workout);
        r.finish(
                "training",
                "The design canvas's block: weeks 1 and 2 done, then Push in week 3 started, its first two"
                        + " bench sets logged and the second corrected.");
    }

    private static Map<String, Object> set(String exercise, int setNo, SessionLog.S set, Instant at, Integer rest) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", UUID.randomUUID().toString());
        body.put("workoutExerciseId", exercise);
        body.put("setNo", setNo);
        body.put("kind", "WORKING");
        body.put("loadEntered", set.load());
        body.put("reps", set.reps());
        body.put("completedAt", at.toString());
        if (rest != null) {
            body.put("restSecondsActual", rest);
        }
        return body;
    }
}
