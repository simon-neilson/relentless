package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.ai.AiTestConfig;
import app.relentless.ai.RecordedClaude;
import app.relentless.support.IntegrationTest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

/**
 * The coach's estimate of a session's burn (FR-TRN-14): it replaces the stand-in from the session's
 * length, the larger of it and the watch's figure counts, and changing the sets asks for it again.
 */
@Import(AiTestConfig.class)
class SessionBurnsIntegrationTest extends IntegrationTest {

    @Autowired
    private RecordedClaude claude;

    @Autowired
    private AiTestConfig.StubBudget budget;

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);

    @AfterEach
    void reset() {
        claude.reset();
        budget.paused.clear();
    }

    @Test
    void theCoachsEstimateFromTheSetsReplacesTheStandInFromTheLength() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = pushTemplate(f.createBlock("Block 1"));
        JsonNode done = new SessionLog(f)
                .session(push, 1, now.minus(Duration.ofMinutes(60)), LiveSessionIntegrationTest.PUSH_WEEK_1);
        String id = done.get("id").stringValue();
        // Until the coach has estimated it, the session's length stands in.
        assertThat(done.get("summary").get("kcalSource").stringValue()).isEqualTo("DEFAULT");

        // The coach gives the session's total, 480, and all of it counts: nothing is taken off for
        // the resting burn over its minutes.
        claude.enqueue("training/session_burn", Map.of("kcal", "480"));
        JsonNode burns = api.body(api.post("/api/v1/workouts/burns", f.user.accessToken(), Map.of()));

        assertThat(burns.get("estimated").intValue()).isEqualTo(1);
        assertThat(burns.get("remaining").intValue()).isZero();
        JsonNode summary = workout(f, id).get("summary");
        assertThat(summary.get("activeKcal").intValue()).isEqualTo(480);
        assertThat(summary.get("kcalSource").stringValue()).isEqualTo("COACH");
        JsonNode entry = api.body(
                api.get("/api/v1/entries/" + summary.get("activityEntryId").stringValue(), f.user.accessToken()));
        assertThat(entry.get("activity").get("activeKcal").intValue()).isEqualTo(480);
        assertThat(entry.get("provenance").stringValue()).isEqualTo("ESTIMATED");
        assertThat(entry.toString())
                .contains("estimated by your coach from its sets")
                .contains("480 kcal in total over about 55 min.")
                .doesNotContain("resting")
                .contains("18 working sets");

        // The coach was shown what was done, under the session_burn task.
        var request = claude.requests().getFirst();
        assertThat(request.model().asString()).isEqualTo("claude-opus-5-5");
        assertThat(request.messages().getFirst().content().toString())
                .contains("Session: Push, week 1")
                .contains("108.2 kg × 5")
                .contains("Sets done: 18");
        assertThat(ownerJdbc().queryForList("select task from app.usage_ledger where user_id = ?", f.user.id()))
                .singleElement()
                .satisfies(row -> assertThat(row.get("task")).isEqualTo(SessionBurns.TASK));

        // Nothing's left to estimate, so asking again doesn't call the coach.
        JsonNode again = api.body(api.post("/api/v1/workouts/burns", f.user.accessToken(), Map.of()));
        assertThat(again.get("estimated").intValue()).isZero();
        assertThat(claude.requests()).hasSize(1);

        // Asked for again with the sets as they were (as when how burns count changed), the session
        // keeps its own estimate without calling the coach.
        ownerJdbc().update("update app.workout_session set kcal_stale = true where id = ?::uuid", id);
        JsonNode kept = api.body(api.post("/api/v1/workouts/burns", f.user.accessToken(), Map.of()));
        assertThat(kept.get("estimated").intValue()).isEqualTo(1);
        assertThat(kept.get("remaining").intValue()).isZero();
        assertThat(claude.requests()).hasSize(1);
        assertThat(workout(f, id).get("summary").get("activeKcal").intValue()).isEqualTo(480);
    }

    @Test
    void aSessionWhoseTypeBurnsNoEnergyGetsNoStandInAndNoEstimateUntilItsSwitchIsOn() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = pushTemplate(f.createBlock("Block 1"));
        // A made-up category and type of the person's own that burn no energy (FR-TRN-41).
        api.get("/api/v1/session-categories", f.user.accessToken());
        java.util.UUID category = java.util.UUID.randomUUID();
        java.util.UUID type = java.util.UUID.randomUUID();
        ownerJdbc().update("""
                insert into app.session_category (id, user_id, key, name, burns_energy, exercise)
                values (?, ?, 'glimmering', decode('00', 'hex') || convert_to('Glimmering', 'UTF8'), false, false)
                """, category, f.user.id());
        ownerJdbc().update("""
                insert into app.session_type (id, user_id, category_id, key, name)
                values (?, ?, ?, 'twinkle', decode('00', 'hex') || convert_to('Twinkle', 'UTF8'))
                """, type, f.user.id(), category);
        SessionLog log = new SessionLog(f);
        JsonNode workout = log.start(push, 1, now.minus(Duration.ofMinutes(60)));
        String id = workout.get("id").stringValue();
        ownerJdbc().update("update app.workout_session set session_type_id = ? where id = ?::uuid", type, id);
        workout = log.set(workout, 0, 1, SessionLog.s("100", 5));
        JsonNode done = log.finish(workout, now.minus(Duration.ofMinutes(10)));

        // No stand-in from its length, and its entry has its minutes but no calories.
        JsonNode summary = done.get("summary");
        assertThat(summary.get("activeKcal").isNull()).isTrue();
        assertThat(summary.get("kcalSource").isNull()).isTrue();
        JsonNode entry = api.body(
                api.get("/api/v1/entries/" + summary.get("activityEntryId").stringValue(), f.user.accessToken()));
        assertThat(entry.get("activity").get("activeKcal").isNull()).isTrue();
        assertThat(entry.get("activity").get("durationMin").intValue()).isEqualTo(50);
        assertThat(entry.get("activity").get("session").get("category").stringValue())
                .isEqualTo("glimmering");
        assertThat(entry.get("activity").get("session").get("burnsEnergy").booleanValue())
                .isFalse();

        // Nothing waits for the coach, so it isn't asked.
        JsonNode burns = api.body(api.post("/api/v1/workouts/burns", f.user.accessToken(), Map.of()));
        assertThat(burns.get("estimated").intValue()).isZero();
        assertThat(burns.get("remaining").intValue()).isZero();
        assertThat(claude.requests()).isEmpty();

        // Turning the category's switch on makes it one the coach estimates, and that counts.
        ownerJdbc().update("update app.session_category set burns_energy = true where id = ?", category);
        claude.enqueue("training/session_burn", Map.of("kcal", "210"));
        burns = api.body(api.post("/api/v1/workouts/burns", f.user.accessToken(), Map.of()));
        assertThat(burns.get("estimated").intValue()).isEqualTo(1);
        assertThat(workout(f, id).get("summary").get("activeKcal").intValue()).isEqualTo(210);
    }

    @Test
    void theLargerOfTheWatchAndTheCoachCountsAndEditingTheSetsAsksAgain() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = pushTemplate(f.createBlock("Block 1"));
        Instant start = now.minus(Duration.ofHours(2));
        // The watch measured 600 in total over the session, 512 of it active: the whole 600 counts.
        watchSession(f, start, 512.0, 600.0);
        JsonNode done = new SessionLog(f).session(push, 1, start, LiveSessionIntegrationTest.PUSH_WEEK_1);
        String id = done.get("id").stringValue();
        assertThat(done.get("summary").get("kcalSource").stringValue()).isEqualTo("WATCH");

        assertThat(done.get("summary").get("activeKcal").intValue()).isEqualTo(600);

        // The coach's total, 670, is higher than the watch's, so it counts.
        claude.enqueue("training/session_burn", Map.of("kcal", "670"));
        api.post("/api/v1/workouts/burns", f.user.accessToken(), Map.of());
        JsonNode summary = workout(f, id).get("summary");
        assertThat(summary.get("activeKcal").intValue()).isEqualTo(670);
        assertThat(summary.get("kcalSource").stringValue()).isEqualTo("COACH");

        // A set changes, so the coach is asked again; now the watch's figure is the larger.
        String setId = workout(f, id)
                .get("exercises")
                .get(0)
                .get("sets")
                .get(0)
                .get("id")
                .stringValue();
        assertThat(api.patch("/api/v1/sets/" + setId, f.user.accessToken(), Map.of("reps", 3)))
                .hasStatusOk();
        claude.enqueue("training/session_burn", Map.of("kcal", "520"));
        JsonNode burns = api.body(api.post("/api/v1/workouts/burns", f.user.accessToken(), Map.of()));
        assertThat(burns.get("estimated").intValue()).isEqualTo(1);
        summary = workout(f, id).get("summary");
        assertThat(summary.get("activeKcal").intValue()).isEqualTo(600);
        assertThat(summary.get("kcalSource").stringValue()).isEqualTo("WATCH");
    }

    @Test
    void theWatchAppsBurnIsOneMoreDeviceComparedNeverAddedAndItsHeartRateIsKept() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = pushTemplate(f.createBlock("Block 1"));
        Instant start = now.minus(Duration.ofHours(2));
        // Another watch recorded the same session through Health Connect: 600 in total.
        watchSession(f, start, 512.0, 600.0);
        SessionLog log = new SessionLog(f);
        JsonNode workout = log.start(push, 1, start);
        List<SessionLog.S> sets = LiveSessionIntegrationTest.PUSH_WEEK_1.get(0);
        workout = log.set(workout, 0, 1, sets.get(0), Map.of("heartRateAvg", 118, "heartRateMax", 131));
        // Logged again from the phone without heart rate, the set keeps the watch's.
        String setId =
                workout.get("exercises").get(0).get("sets").get(0).get("id").stringValue();
        workout = log.set(workout, 0, 1, sets.get(0), Map.of("id", setId));
        JsonNode set = workout.get("exercises").get(0).get("sets").get(0);
        assertThat(set.get("heartRateAvg").intValue()).isEqualTo(118);
        assertThat(set.get("heartRateMax").intValue()).isEqualTo(131);

        // The watch app measured 640: the larger of the two counts, never 1,240.
        var finished = api.post(
                "/api/v1/workouts/" + workout.get("id").stringValue() + "/finish",
                f.user.accessToken(),
                Map.of(
                        "endedAt", start.plus(Duration.ofMinutes(58)).toString(),
                        "wearKcal", 640,
                        "heartRateAvg", 112,
                        "heartRateMax", 158));
        assertThat(finished).hasStatusOk();
        JsonNode summary = api.body(finished).get("summary");
        assertThat(summary.get("activeKcal").intValue()).isEqualTo(640);
        assertThat(summary.get("kcalSource").stringValue()).isEqualTo("WATCH");
        assertThat(summary.get("heartRateAvg").intValue()).isEqualTo(112);
        assertThat(summary.get("heartRateMax").intValue()).isEqualTo(158);

        // The coach's 700 is larger again, so it counts instead; still nothing is added up.
        claude.enqueue("training/session_burn", Map.of("kcal", "700"));
        api.post("/api/v1/workouts/burns", f.user.accessToken(), Map.of());
        summary = workout(f, workout.get("id").stringValue()).get("summary");
        assertThat(summary.get("activeKcal").intValue()).isEqualTo(700);
        assertThat(summary.get("kcalSource").stringValue()).isEqualTo("COACH");
    }

    @Test
    void aRepeatSessionReusesTheCoachsEstimateScaledByVolumeWithoutAskingAgain() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = pushTemplate(f.createBlock("Block 1"));
        SessionLog log = new SessionLog(f);
        JsonNode week1 = log.session(push, 1, now.minus(Duration.ofDays(8)), LiveSessionIntegrationTest.PUSH_WEEK_1);
        JsonNode week2 = log.session(push, 2, now.minus(Duration.ofDays(1)), LiveSessionIntegrationTest.PUSH_WEEK_2);

        // Both wait for an estimate: the coach is asked once, for the older, and the newer reuses it.
        // The coach gives the session's total, 470 kcal, and all of it counts.
        claude.enqueue("training/session_burn", Map.of("kcal", "470"));
        JsonNode burns = api.body(api.post("/api/v1/workouts/burns", f.user.accessToken(), Map.of()));

        assertThat(burns.get("estimated").intValue()).isEqualTo(2);
        assertThat(claude.requests()).hasSize(1);
        assertThat(claude.requests().getFirst().messages().getFirst().content().toString())
                .contains("Session: Push, week 1");
        BigDecimal ratio = week2.get("volume")
                .decimalValue()
                .divide(week1.get("volume").decimalValue(), 6, RoundingMode.HALF_EVEN);
        int scaled = BigDecimal.valueOf(470)
                .multiply(ratio)
                .setScale(0, RoundingMode.HALF_EVEN)
                .intValueExact();
        JsonNode summary = workout(f, week2.get("id").stringValue()).get("summary");
        assertThat(summary.get("activeKcal").intValue()).isEqualTo(scaled).isNotEqualTo(470);
        assertThat(summary.get("kcalSource").stringValue()).isEqualTo("COACH");
        JsonNode entry = api.body(
                api.get("/api/v1/entries/" + summary.get("activityEntryId").stringValue(), f.user.accessToken()));
        assertThat(entry.toString()).contains("Scaled from your coach's estimate for Push on");

        // A session with different exercises isn't a repeat, so the coach is asked.
        List<List<SessionLog.S>> fewer = new java.util.ArrayList<>(LiveSessionIntegrationTest.PUSH_WEEK_2);
        fewer.set(0, List.of());
        log.session(push, 3, now.minus(Duration.ofHours(3)), fewer);
        claude.enqueue("training/session_burn", Map.of("kcal", "350"));
        burns = api.body(api.post("/api/v1/workouts/burns", f.user.accessToken(), Map.of()));
        assertThat(burns.get("estimated").intValue()).isEqualTo(1);
        assertThat(claude.requests()).hasSize(2);
    }

    @Test
    void theServerWorksThroughTheBurnsWithoutTheAppAsking() throws InterruptedException {
        TrainingFixture f = TrainingFixture.library(api);
        String push = pushTemplate(f.createBlock("Block 1"));
        SessionLog log = new SessionLog(f);
        log.session(push, 1, now.minus(Duration.ofDays(8)), LiveSessionIntegrationTest.PUSH_WEEK_1);
        List<List<SessionLog.S>> fewer = new java.util.ArrayList<>(LiveSessionIntegrationTest.PUSH_WEEK_2);
        fewer.set(0, List.of());
        log.session(push, 2, now.minus(Duration.ofDays(1)), fewer);
        claude.enqueue("training/session_burn", Map.of("kcal", "400"));
        claude.enqueue("training/session_burn", Map.of("kcal", "380"));

        JsonNode started = api.body(api.post("/api/v1/workouts/burns/start", f.user.accessToken(), Map.of()));
        assertThat(started.get("remaining").intValue()).isBetween(0, 2);

        JsonNode status = started;
        Instant deadline = Instant.now().plusSeconds(20);
        while (status.get("running").booleanValue() && Instant.now().isBefore(deadline)) {
            Thread.sleep(100);
            status = api.body(api.get("/api/v1/workouts/burns/status", f.user.accessToken()));
        }
        assertThat(status.get("running").booleanValue()).isFalse();
        assertThat(status.get("remaining").intValue()).isZero();
        assertThat(claude.requests()).hasSize(2);

        // With nothing left, starting again does nothing.
        JsonNode again = api.body(api.post("/api/v1/workouts/burns/start", f.user.accessToken(), Map.of()));
        assertThat(again.get("running").booleanValue()).isFalse();
        assertThat(again.get("remaining").intValue()).isZero();
        assertThat(claude.requests()).hasSize(2);
    }

    @Test
    void theServerStopsWhenTheCoachIsPausedAndLeavesTheRestWaiting() throws InterruptedException {
        TrainingFixture f = TrainingFixture.library(api);
        new SessionLog(f)
                .session(
                        pushTemplate(f.createBlock("Block 1")),
                        1,
                        now.minus(Duration.ofMinutes(60)),
                        LiveSessionIntegrationTest.PUSH_WEEK_1);
        budget.paused.add(f.user.id());

        api.post("/api/v1/workouts/burns/start", f.user.accessToken(), Map.of());
        JsonNode status = api.body(api.get("/api/v1/workouts/burns/status", f.user.accessToken()));
        Instant deadline = Instant.now().plusSeconds(20);
        while (status.get("running").booleanValue() && Instant.now().isBefore(deadline)) {
            Thread.sleep(200);
            status = api.body(api.get("/api/v1/workouts/burns/status", f.user.accessToken()));
        }
        assertThat(status.get("running").booleanValue()).isFalse();
        assertThat(status.get("remaining").intValue()).isEqualTo(1);
        assertThat(claude.requests()).isEmpty();
    }

    @Test
    void aPausedBudgetOrTheTaskTurnedOffLeavesTheStandIn() {
        TrainingFixture paused = TrainingFixture.library(api);
        new SessionLog(paused)
                .session(
                        pushTemplate(paused.createBlock("Block 1")),
                        1,
                        now.minus(Duration.ofMinutes(60)),
                        LiveSessionIntegrationTest.PUSH_WEEK_1);
        budget.paused.add(paused.user.id());
        TrainingFixture off = TrainingFixture.library(api);
        new SessionLog(off)
                .session(
                        pushTemplate(off.createBlock("Block 1")),
                        1,
                        now.minus(Duration.ofMinutes(60)),
                        LiveSessionIntegrationTest.PUSH_WEEK_1);
        assertThat(api.patch("/api/v1/ai/tasks/session_burn", off.user.accessToken(), Map.of("enabled", false)))
                .hasStatusOk();

        for (TrainingFixture f : List.of(paused, off)) {
            JsonNode burns = api.body(api.post("/api/v1/workouts/burns", f.user.accessToken(), Map.of()));
            assertThat(burns.get("estimated").intValue()).isZero();
            assertThat(burns.get("remaining").intValue()).isEqualTo(1);
        }
        assertThat(claude.requests()).isEmpty();
    }

    private JsonNode workout(TrainingFixture f, String id) {
        return api.body(api.get("/api/v1/workouts/" + id, f.user.accessToken()));
    }

    private void watchSession(TrainingFixture f, Instant start, double activeKcal, double totalKcal) {
        assertThat(api.post(
                        "/api/v1/sync/health-connect",
                        f.user.accessToken(),
                        Map.of(
                                "exercises",
                                List.of(Map.of(
                                        "externalId",
                                        "e-push",
                                        "version",
                                        "v1",
                                        "startAt",
                                        start.plus(Duration.ofMinutes(2)).toString(),
                                        "endAt",
                                        start.plus(Duration.ofMinutes(60)).toString(),
                                        "exerciseType",
                                        "STRENGTH_TRAINING",
                                        "activeKcal",
                                        activeKcal,
                                        "totalKcal",
                                        totalKcal)))))
                .hasStatusOk();
    }

    private static String pushTemplate(JsonNode block) {
        return block.get("sessions").get(0).get("id").stringValue();
    }
}
