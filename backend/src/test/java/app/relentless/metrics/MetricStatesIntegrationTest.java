package app.relentless.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** Each metric's state, end to end (SPEC FR-MET-02 to FR-MET-05). Made-up figures only. */
class MetricStatesIntegrationTest extends IntegrationTest {

    private static final String SYNC = "/api/v1/sync/health-connect";
    private static final String APP = "com.example.health";

    @Test
    void sleepThatStoppedIsLateAndStepsThatNeverCameHaveNoSource() {
        TestUser user = Consents.consentedUser(api);
        LocalDate today = today(user);
        syncSleep(user, today.minusDays(6), 10);

        JsonNode states = states(user, "sleep.duration,activity.steps,sessions.workout.count,intake.kcal");

        JsonNode sleep = state(states, "sleep.duration");
        assertThat(sleep.get("state").stringValue()).isEqualTo("LATE");
        assertThat(sleep.get("cause").stringValue()).isIn("STOPPED", "PHONE_NOT_SYNCED");
        assertThat(sleep.get("lastOn").stringValue()).isNotBlank();
        assertThat(sleep.get("types").get(0).get("key").stringValue()).isEqualTo("sleep");
        JsonNode steps = state(states, "activity.steps");
        assertThat(steps.get("state").stringValue()).isEqualTo("NO_SOURCE");
        assertThat(steps.get("cause").stringValue()).isEqualTo("NEVER");
        JsonNode food = state(states, "intake.kcal");
        assertThat(food.get("state").stringValue()).isEqualTo("NO_SOURCE");
        assertThat(food.get("cause").stringValue()).isEqualTo("NOT_IN_USE");
    }

    @Test
    void sleepArrivingIsComingIn() {
        TestUser user = Consents.consentedUser(api);
        syncSleep(user, today(user), 10);

        JsonNode sleep = state(states(user, "sleep.duration"), "sleep.duration");

        assertThat(sleep.get("state").stringValue()).isEqualTo("COMING_IN");
        assertThat(sleep.get("cause").isNull()).isTrue();
    }

    @Test
    void keyMetricsAreListedInOrderAndCanBeMarkedNotTracked() {
        TestUser user = Consents.consentedUser(api);

        JsonNode key = api.body(ok(api.get("/api/v1/metrics/key", user.accessToken())));

        List<String> metrics = new ArrayList<>();
        key.get("states").forEach(s -> metrics.add(s.get("metric").stringValue()));
        assertThat(metrics)
                .startsWith(
                        "activity.steps",
                        "sleep.duration",
                        "heart.resting",
                        "heart.avg",
                        "measurement.weight",
                        "workouts.count");
        JsonNode marked = api.body(ok(
                api.put("/api/v1/metrics/sleep.duration/not-tracked", user.accessToken(), Map.of("notTracked", true))));
        assertThat(marked.get("notTracked").booleanValue()).isTrue();
    }

    @Test
    void ignoringALateMetricHidesItUntilWarnedAgain() {
        TestUser user = Consents.consentedUser(api);
        syncSleep(user, today(user).minusDays(6), 10);

        JsonNode ignored = api.body(
                ok(api.post("/api/v1/metrics/ignored", user.accessToken(), Map.of("metric", "sleep.duration"))));
        assertThat(ignored.get("state").stringValue()).isEqualTo("IGNORED");

        JsonNode back = api.body(ok(api.delete("/api/v1/metrics/ignored/sleep.duration", user.accessToken(), null)));
        assertThat(back.get("state").stringValue()).isEqualTo("LATE");
    }

    @Test
    void onlyALateMetricCanBeIgnored() {
        TestUser user = Consents.consentedUser(api);

        MvcTestResult result =
                api.post("/api/v1/metrics/ignored", user.accessToken(), Map.of("metric", "activity.steps"));

        assertThat(result).hasStatus(409);
    }

    private LocalDate today(TestUser user) {
        return LocalDate.parse(states(user, "activity.steps").get("today").stringValue());
    }

    /** A night's sleep ending on each of {@code nights} days up to {@code last}, in UTC so the day is clear. */
    private void syncSleep(TestUser user, LocalDate last, int nights) {
        List<Map<String, Object>> sleep = new ArrayList<>();
        for (int i = 0; i < nights; i++) {
            Instant end =
                    last.minusDays(i).atTime(12, 0).atZone(ZoneId.of("UTC")).toInstant();
            Instant start = end.minus(Duration.ofHours(7));
            Map<String, Object> night = new LinkedHashMap<>();
            night.put("externalId", "s-" + i);
            night.put("version", "v1");
            night.put("startAt", start.toString());
            night.put("endAt", end.toString());
            night.put(
                    "stages", List.of(Map.of("stage", "light", "startAt", start.toString(), "endAt", end.toString())));
            night.put("dataOrigin", APP);
            sleep.add(night);
        }
        ok(api.post(SYNC, user.accessToken(), Map.of("sleep", sleep)));
    }

    private JsonNode states(TestUser user, String metrics) {
        return api.body(ok(api.get("/api/v1/metrics/states?metrics=" + metrics, user.accessToken())));
    }

    private static JsonNode state(JsonNode states, String metric) {
        for (JsonNode s : states.get("states")) {
            if (s.get("metric").stringValue().equals(metric)) {
                return s;
            }
        }
        throw new AssertionError("No state for " + metric);
    }

    private static MvcTestResult ok(MvcTestResult result) {
        assertThat(result).hasStatusOk();
        return result;
    }
}
