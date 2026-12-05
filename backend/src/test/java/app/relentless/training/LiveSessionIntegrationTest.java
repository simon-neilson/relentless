package app.relentless.training;

import static app.relentless.training.SessionLog.s;
import static app.relentless.training.TrainingTestSupport.strings;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.training.SessionLog.S;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Logging a session (FR-TRN-07 to FR-TRN-15), replaying the example Push sessions from the design
 * canvas. Week 2's bench and incline sets are the canvas's; the other sets are chosen so each
 * exercise's volume matches the block grid (week 1: 2,382 · 1,105 · 631 · 577 · 540; week 2:
 * 2,163 · 1,170 · 608 · 630 · 631).
 */
class LiveSessionIntegrationTest extends IntegrationTest {

    static final List<List<S>> PUSH_WEEK_1 = List.of(
            List.of(s("108.2", 5), s("68.2", 7), s("68.2", 10), s("68.2", 10)),
            List.of(s("40", 5), s("40", 6), s("35", 9), s("35", 10)),
            List.of(s("21", 10), s("21", 10), s("21.1", 10)),
            List.of(s("14.4", 10), s("14.4", 10), s("14.4", 10), s("14.5", 10)),
            List.of(s("18", 10), s("18", 10), s("18", 10)));

    static final List<List<S>> PUSH_WEEK_2 = List.of(
            List.of(s("98.2", 7), s("88.2", 6), s("78.2", 6), s("68.2", 7)),
            List.of(s("40", 11), s("40", 7), s("35", 6), s("30", 8)),
            List.of(s("20.3", 10), s("20.3", 10), s("20.2", 10)),
            List.of(s("15.75", 10), s("15.75", 10), s("15.75", 10), s("15.75", 10)),
            List.of(s("21", 10), s("21", 10), s("21.1", 10)));

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);

    @Test
    void theLiveOverviewShowsEverySetBesideLastWeekWithVolumeToBeatAndPace() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = pushTemplate(f.createBlock("Block 4"));
        SessionLog log = new SessionLog(f);
        JsonNode week1 = log.session(push, 1, now.minus(Duration.ofDays(14)), PUSH_WEEK_1);
        JsonNode week2 = log.session(push, 2, now.minus(Duration.ofDays(7)), PUSH_WEEK_2);

        assertThat(week1.get("volume").decimalValue()).isEqualByComparingTo("5235.4");
        assertThat(week2.get("volume").decimalValue()).isEqualByComparingTo("5202.2");
        assertThat(week2.get("summary").get("percentChange").doubleValue()).isEqualTo(-0.6);
        assertThat(week2.get("exercises").get(0).get("volume").decimalValue()).isEqualByComparingTo("2163.2");
        assertThat(week2.get("exercises").get(0).get("previousVolume").decimalValue())
                .isEqualByComparingTo("2382.4");

        // Week 3, two sets in: 98.2 × 8, 88.2 × 7.
        JsonNode live = log.start(push, 3, now.minus(Duration.ofMinutes(32)));
        live = log.set(live, 0, 1, s("98.2", 8));
        live = log.set(live, 0, 2, s("88.2", 7));

        assertThat(live.get("name").stringValue()).isEqualTo("Push");
        assertThat(live.get("weekNo").intValue()).isEqualTo(3);
        assertThat(live.get("volume").decimalValue()).isEqualByComparingTo("1403");
        assertThat(live.get("previousVolume").decimalValue()).isEqualByComparingTo("5202.2");
        assertThat(live.get("previousSessionId").stringValue())
                .isEqualTo(week2.get("id").stringValue());
        assertThat(live.get("setsDone").intValue()).isEqualTo(2);
        assertThat(live.get("setsPlanned").intValue()).isEqualTo(18);
        assertThat(live.get("beatPrevious").booleanValue()).isFalse();
        JsonNode pace = live.get("pace");
        assertThat(pace.get("today").decimalValue()).isEqualByComparingTo("1403");
        assertThat(pace.get("last").decimalValue()).isEqualByComparingTo("1216.6");
        assertThat(pace.get("percent").doubleValue()).isEqualTo(15.3);

        JsonNode bench = live.get("exercises").get(0);
        assertThat(bench.get("name").stringValue()).isEqualTo("Unilateral Bench Machine");
        assertThat(bench.get("setsDone").intValue()).isEqualTo(2);
        assertThat(bench.get("plannedSets").intValue()).isEqualTo(4);
        assertThat(bench.get("volume").decimalValue()).isEqualByComparingTo("1403");
        assertThat(bench.get("previousVolume").decimalValue()).isEqualByComparingTo("2163.2");
        assertThat(bench.get("pace").get("percent").doubleValue()).isEqualTo(15.3);
        assertThat(bench.get("restSeconds").intValue()).isEqualTo(90);
        JsonNode rows = bench.get("sets");
        assertThat(rows).hasSize(4);
        assertThat(rows.get(0).get("done").booleanValue()).isTrue();
        assertThat(lastWeek(rows.get(0))).isEqualTo("98.20 × 7");
        assertThat(rows.get(0).get("volumeChange").decimalValue()).isEqualByComparingTo("98.2");
        assertThat(rows.get(1).get("volumeChange").decimalValue()).isEqualByComparingTo("88.2");
        // The current set and the next keep the weight just used (88.2 × 7), not last week's
        // 78.2 and 68.2: the weight doesn't jump between sets.
        assertThat(rows.get(2).get("done").booleanValue()).isFalse();
        assertThat(lastWeek(rows.get(2))).isEqualTo("78.20 × 6");
        assertThat(suggested(rows.get(2))).isEqualTo("88.20 × 7");
        assertThat(suggested(rows.get(3))).isEqualTo("88.20 × 7");

        // Up next: Incline smith press with last week's sets.
        JsonNode incline = live.get("exercises").get(1);
        assertThat(incline.get("previousVolume").decimalValue()).isEqualByComparingTo("1170");
        assertThat(incline.get("lastTime")
                        .valueStream()
                        .map(set -> set.get("loadEntered")
                                        .decimalValue()
                                        .stripTrailingZeros()
                                        .toPlainString() + " × "
                                + set.get("reps").intValue())
                        .toList())
                .containsExactly("40 × 11", "40 × 7", "35 × 6", "30 × 8");
        // 40 × 11 topped the 6–10 range, so the first set goes up a step. The incline's weight has
        // moved by 5 kg again and again (40 → 35 → 40), so its learned step is 5, not the 2.5 set
        // on the exercise (FR-TRN-27).
        assertThat(incline.get("weightStep").decimalValue()).isEqualByComparingTo("5");
        assertThat(incline.get("weightStepLearned").booleanValue()).isTrue();
        assertThat(suggested(incline.get("sets").get(0))).isEqualTo("45.00 × 6");
        // The bench has never repeated a jump, so it keeps its own 10 kg step.
        assertThat(bench.get("weightStep").decimalValue()).isEqualByComparingTo("10");
        assertThat(bench.get("weightStepLearned").booleanValue()).isFalse();
    }

    @Test
    void stepsAndSetsAreLearnedAcrossBlocksAndRestsFollowTheSetBefore() {
        TrainingFixture f = TrainingFixture.library(api);
        String oldPush = pushTemplate(f.createBlock("Block 4"));
        SessionLog log = new SessionLog(f);
        // A machine with a 7 kg stack step. Week 1: four sets. Week 2: five, with rests set per set.
        JsonNode week1 = log.start(oldPush, 1, now.minus(Duration.ofDays(14)));
        week1 = log.set(week1, 0, 1, s("59", 10), Map.of("restSecondsActual", 120));
        week1 = log.set(week1, 0, 2, s("66", 8), Map.of("restSecondsActual", 120));
        week1 = log.set(week1, 0, 3, s("66", 8));
        week1 = log.set(week1, 0, 4, s("73", 6));
        log.finish(week1, now.minus(Duration.ofDays(14)).plus(Duration.ofMinutes(50)));
        JsonNode week2 = log.start(oldPush, 2, now.minus(Duration.ofDays(7)));
        week2 = log.set(week2, 0, 1, s("66", 10), Map.of("restSecondsActual", 150));
        week2 = log.set(week2, 0, 2, s("73", 8));
        week2 = log.set(week2, 0, 3, s("73", 8), Map.of("restSecondsActual", 180));
        week2 = log.set(week2, 0, 4, s("80", 6));
        week2 = log.set(week2, 0, 5, s("80", 6), Map.of("restSecondsActual", 240));
        log.finish(week2, now.minus(Duration.ofDays(7)).plus(Duration.ofMinutes(50)));

        // A new block: its Push plans 4 bench sets, but the bench starts where it left off.
        String newPush = pushTemplate(f.createBlock("Block 5"));
        JsonNode live = log.start(newPush, 1, now.minus(Duration.ofMinutes(5)));
        JsonNode bench = live.get("exercises").get(0);
        assertThat(bench.get("plannedSets").intValue()).isEqualTo(5);
        assertThat(bench.get("sets")).hasSize(5);
        assertThat(bench.get("weightStep").decimalValue()).isEqualByComparingTo("7");
        assertThat(bench.get("weightStepLearned").booleanValue()).isTrue();
        // 66 × 10 topped the range: one learned step up.
        assertThat(suggested(bench.get("sets").get(0))).isEqualTo("73.00 × 6");
        // Rests aren't learned from past sessions: every set starts at the block's planned rest
        // (FR-TRN-27, Simon 1 Dec 2026).
        int planned = bench.get("restSeconds").intValue();
        assertThat(bench.get("sets").valueStream().map(r -> r.get("restSeconds").intValue()))
                .containsOnly(planned);
        // An exercise never done keeps the template's sets, the exercise's step and its rest.
        JsonNode incline = live.get("exercises").get(1);
        assertThat(incline.get("plannedSets").intValue()).isEqualTo(4);
        assertThat(incline.get("weightStepLearned").booleanValue()).isFalse();
        assertThat(incline.get("sets").get(0).get("restSeconds").intValue()).isEqualTo(90);
        assertThat(live.get("setsPlanned").intValue()).isEqualTo(19);

        // A set's rest is logged with it, and changed when its timer is.
        live = log.set(live, 0, 1, s("73", 7), Map.of("restSecondsActual", 135));
        assertThat(live.get("exercises")
                        .get(0)
                        .get("sets")
                        .get(0)
                        .get("restSeconds")
                        .intValue())
                .isEqualTo(135);
        // The sets after it follow it.
        assertThat(live.get("exercises")
                        .get(0)
                        .get("sets")
                        .valueStream()
                        .map(r -> r.get("restSeconds").intValue()))
                .containsOnly(135);
        String setId = live.get("exercises").get(0).get("sets").get(0).get("id").stringValue();
        live = api.body(api.patch("/api/v1/sets/" + setId, f.user.accessToken(), Map.of("restSecondsActual", 165)));
        JsonNode done = live.get("exercises").get(0).get("sets").get(0);
        assertThat(done.get("restSeconds").intValue()).isEqualTo(165);
        assertThat(live.get("exercises")
                        .get(0)
                        .get("sets")
                        .get(1)
                        .get("restSeconds")
                        .intValue())
                .isEqualTo(165);
        assertThat(done.get("loadEntered").decimalValue()).isEqualByComparingTo("73");
    }

    @Test
    void aSetWithItsRestTickOffRecordsNoRestAndTheSetsAfterFollowIt() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = pushTemplate(f.createBlock("Block 4"));
        SessionLog log = new SessionLog(f);
        JsonNode live = log.start(push, 1, now.minus(Duration.ofMinutes(5)));
        JsonNode bench = live.get("exercises").get(0);
        int planned = bench.get("restSeconds").intValue();
        // The block's "Rest after each set" is on by default (FR-TRN-05).
        assertThat(bench.get("restAfter").booleanValue()).isTrue();
        assertThat(bench.get("sets").valueStream().map(r -> r.get("restOff").booleanValue()))
                .containsOnly(false);

        // Off: no rest is recorded, whatever the timer said, and the length is kept (FR-TRN-10).
        live = log.set(live, 0, 1, s("73", 7), Map.of("restSecondsActual", 120, "restOff", true));
        JsonNode sets = live.get("exercises").get(0).get("sets");
        assertThat(sets.valueStream().map(r -> r.get("restOff").booleanValue())).containsOnly(true);
        assertThat(sets.valueStream().map(r -> r.get("restSeconds").intValue())).containsOnly(planned);

        // Back on, with a rest: the sets after follow it.
        live = log.set(live, 0, 2, s("73", 7), Map.of("restSecondsActual", 150));
        sets = live.get("exercises").get(0).get("sets");
        assertThat(sets.get(0).get("restOff").booleanValue()).isTrue();
        assertThat(sets.get(1).get("restOff").booleanValue()).isFalse();
        assertThat(sets.get(2).get("restOff").booleanValue()).isFalse();
        assertThat(sets.get(2).get("restSeconds").intValue()).isEqualTo(150);
    }

    @Test
    void finishingGivesTheSummaryRecordsAndCaloriesAsAnActivityEntry() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = pushTemplate(f.createBlock("Block 4"));
        SessionLog log = new SessionLog(f);
        log.session(push, 1, now.minus(Duration.ofDays(14)), PUSH_WEEK_1);
        log.session(push, 2, now.minus(Duration.ofDays(7)), PUSH_WEEK_2);

        JsonNode done = log.session(
                push,
                3,
                now.minus(Duration.ofMinutes(60)),
                List.of(
                        List.of(s("98.2", 8), s("88.2", 7), s("78.2", 6), s("68.2", 6)),
                        List.of(s("42.5", 9), s("40", 8), s("37.5", 7), s("35", 7)),
                        List.of(s("21", 10), s("21", 10), s("22", 10)),
                        List.of(s("16.5", 10), s("16.5", 10), s("16.5", 10), s("16.8", 10)),
                        List.of(s("22.7", 10), s("22.7", 10), s("22.7", 10))));

        assertThat(done.get("status").stringValue()).isEqualTo("FINISHED");
        assertThat(done.get("volume").decimalValue()).isEqualByComparingTo("5475.4");
        assertThat(done.get("beatPrevious").booleanValue()).isTrue();
        JsonNode summary = done.get("summary");
        assertThat(summary.get("durationMinutes").intValue()).isEqualTo(58);
        assertThat(summary.get("sets").intValue()).isEqualTo(18);
        assertThat(summary.get("percentChange").doubleValue()).isEqualTo(5.3);
        JsonNode byExercise = summary.get("byExercise");
        assertThat(strings(byExercise, "name"))
                .containsExactly(
                        "Unilateral Bench Machine",
                        "Incline smith press",
                        "Cable flies flat",
                        "OH tricep cable extensions",
                        "Cable tricep pulldowns");
        assertThat(byExercise.get(0).get("volume").decimalValue()).isEqualByComparingTo("2281.4");
        assertThat(byExercise.get(0).get("percentChange").doubleValue()).isEqualTo(5.5);
        assertThat(byExercise.get(2).get("volume").decimalValue()).isEqualByComparingTo("640");
        assertThat(byExercise.get(2).get("percentChange").doubleValue()).isEqualTo(5.3);
        assertThat(byExercise.get(3).get("percentChange").doubleValue()).isEqualTo(5.2);

        // The canvas's two records: 98.2 × 8 is the most reps at 98.2 kg, and 42.5 × 9 the best
        // estimated one-rep max on the incline press (55.3 kg).
        JsonNode records = summary.get("records");
        assertThat(records.valueStream()
                        .anyMatch(r -> r.get("kind").stringValue().equals("MOST_REPS_AT_LOAD")
                                && r.get("exerciseName").stringValue().equals("Unilateral Bench Machine")
                                && r.get("value").decimalValue().intValue() == 8
                                && r.get("atLoad").decimalValue().compareTo(new java.math.BigDecimal("98.2")) == 0))
                .isTrue();
        assertThat(records.valueStream()
                        .anyMatch(r -> r.get("kind").stringValue().equals("BEST_E1RM")
                                && r.get("exerciseName").stringValue().equals("Incline smith press")
                                && r.get("value").decimalValue().compareTo(new java.math.BigDecimal("55.25")) == 0))
                .isTrue();
        assertThat(records.valueStream()
                        .anyMatch(r -> r.get("kind").stringValue().equals("SESSION_VOLUME")))
                .isTrue();
        // The bench was heavier in week 1, so no heaviest-load record there.
        assertThat(records.valueStream()
                        .noneMatch(r -> r.get("kind").stringValue().equals("HEAVIEST_LOAD")
                                && r.get("exerciseName").stringValue().equals("Unilateral Bench Machine")))
                .isTrue();

        // No watch session: 58 minutes at the default 6 kcal a minute, as a gym activity for the day.
        assertThat(summary.get("activeKcal").intValue()).isEqualTo(348);
        assertThat(summary.get("kcalSource").stringValue()).isEqualTo("DEFAULT");
        JsonNode entry = activityEntry(f, summary.get("activityEntryId").stringValue());
        assertThat(entry.get("source").stringValue()).isEqualTo("WORKOUT");
        assertThat(entry.get("provenance").stringValue()).isEqualTo("ESTIMATED");
        assertThat(entry.get("description").stringValue()).isEqualTo("Push · Week 3");
        // Its word is its session type's key: everything in Train so far is the starter type (FR-TRN-39).
        assertThat(entry.get("activity").get("type").stringValue())
                .isEqualTo(app.relentless.sessions.SessionCatalog.starter().existing());
        assertThat(entry.get("activity").get("durationMin").intValue()).isEqualTo(58);
        assertThat(entry.get("activity").get("activeKcal").intValue()).isEqualTo(348);
        // And the day's energy balance counts it.
        JsonNode effective = api.body(api.get(
                        "/api/v1/effective?from=" + entry.get("occurredOn").stringValue() + "&to="
                                + entry.get("occurredOn").stringValue(),
                        f.user.accessToken()))
                .get(0);
        assertThat(effective.get("activeKcal").get("value").intValue()).isEqualTo(348);
    }

    @Test
    void anOverlappingWatchSessionGivesTheCaloriesAndTheLibraryLearnsFromIt() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = pushTemplate(f.createBlock("Block 4"));
        Instant start = now.minus(Duration.ofHours(2));
        assertThat(api.post(
                        "/api/v1/library/activities",
                        f.user.accessToken(),
                        Map.of("name", "Push", "type", "gym", "basis", "PER_HOUR", "typicalActiveKcal", 300)))
                .hasStatus(HttpStatus.CREATED);
        // The watch recorded it, and the phone synced it before the session was finished.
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
                                        512.0)))))
                .hasStatusOk();

        JsonNode done = new SessionLog(f).session(push, 1, start, PUSH_WEEK_1);

        assertThat(done.get("summary").get("activeKcal").intValue()).isEqualTo(512);
        assertThat(done.get("summary").get("kcalSource").stringValue()).isEqualTo("WATCH");
        assertThat(activityEntry(f, done.get("summary").get("activityEntryId").stringValue())
                        .get("provenance")
                        .stringValue())
                .isEqualTo("PRECISE");
        // With no earlier Push, there's nothing to beat and no records.
        assertThat(done.get("previousVolume").isNull()).isTrue();
        assertThat(done.get("summary").get("records")).isEmpty();
        // The library's Push learned the watch's burn.
        JsonNode activities = api.body(api.get("/api/v1/library/activities", f.user.accessToken()));
        assertThat(activities.toString()).contains("DEVICE");
    }

    @Test
    void theNextSessionFollowsTheBlockAndBringsTheVolumeToBeat() {
        TrainingFixture f = TrainingFixture.library(api);
        JsonNode block = f.createBlock("Block 4");
        SessionLog log = new SessionLog(f);

        JsonNode first = api.body(api.get("/api/v1/training/next", f.user.accessToken()));
        assertThat(first.get("name").stringValue()).isEqualTo("Push");
        assertThat(first.get("weekNo").intValue()).isEqualTo(1);
        assertThat(first.get("sets").intValue()).isEqualTo(18);
        assertThat(first.get("volumeToBeat").isNull()).isTrue();

        log.session(pushTemplate(block), 1, now.minus(Duration.ofDays(6)), PUSH_WEEK_1);
        JsonNode second = api.body(api.get("/api/v1/training/next", f.user.accessToken()));
        assertThat(second.get("name").stringValue()).isEqualTo("Pull");
        assertThat(second.get("weekNo").intValue()).isEqualTo(1);

        // Skip ahead: after the week's last session, the cursor wraps to Push in week 2.
        JsonNode lower = block.get("sessions").get(4);
        log.session(
                lower.get("id").stringValue(),
                1,
                now.minus(Duration.ofDays(2)),
                List.of(List.of(s("60", 8), s("60", 7), s("50", 7))));
        JsonNode third = api.body(api.get("/api/v1/training/next", f.user.accessToken()));
        assertThat(third.get("name").stringValue()).isEqualTo("Push");
        assertThat(third.get("weekNo").intValue()).isEqualTo(2);
        assertThat(third.get("volumeToBeat").decimalValue()).isEqualByComparingTo("5235.4");
    }

    @Test
    void finishingTheLastSessionOfTheLastWeekCompletesTheBlock() {
        TrainingFixture f = TrainingFixture.library(api);
        var result = api.post(
                "/api/v1/blocks",
                f.user.accessToken(),
                Map.of(
                        "name",
                        "Deload",
                        "weeks",
                        1,
                        "sessions",
                        List.of(Map.of(
                                "name",
                                "Full",
                                "exercises",
                                List.of(Map.of(
                                        "exerciseId", f.id("Leg press"), "sets", 1, "repMin", 8, "repMax", 12))))));
        JsonNode block = api.body(result);

        JsonNode done = new SessionLog(f)
                .session(
                        block.get("sessions").get(0).get("id").stringValue(),
                        1,
                        now.minus(Duration.ofHours(2)),
                        List.of(List.of(s("100", 10))));

        assertThat(done.get("summary").get("blockComplete").booleanValue()).isTrue();
        assertThat(api.body(api.get("/api/v1/blocks/" + block.get("id").stringValue(), f.user.accessToken()))
                        .get("status")
                        .stringValue())
                .isEqualTo("COMPLETED");
        assertThat(api.body(api.get("/api/v1/training/next", f.user.accessToken()))
                        .get("sessionTemplateId")
                        .isNull())
                .isTrue();
    }

    @Test
    void midSessionYouCanAddSetsWarmUpsSwapAndAddExercises() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = pushTemplate(f.createBlock("Block 4"));
        SessionLog log = new SessionLog(f);
        JsonNode live = log.start(push, 1, now.minus(Duration.ofMinutes(20)));
        String id = live.get("id").stringValue();

        // A warm-up isn't counted, and a fifth set adds a row.
        live = log.set(live, 0, 1, s("40", 10), Map.of("kind", "WARMUP"));
        live = log.set(live, 0, 2, s("98.2", 7));
        live = log.set(live, 0, 5, s("60", 12), Map.of("kind", "DROP", "rpe", 9));
        JsonNode bench = live.get("exercises").get(0);
        assertThat(live.get("volume").decimalValue()).isEqualByComparingTo("1407.4");
        assertThat(bench.get("sets")).hasSize(5);
        assertThat(bench.get("plannedSets").intValue()).isEqualTo(5);
        assertThat(bench.get("setsDone").intValue()).isEqualTo(2);

        // Swap the flies for something else today; the template stays.
        String fliesEntry = live.get("exercises").get(2).get("id").stringValue();
        live = api.body(api.patch(
                "/api/v1/workouts/" + id + "/exercises/" + fliesEntry,
                f.user.accessToken(),
                Map.of("exerciseId", f.id("Machine decline press"), "plannedSets", 2)));
        JsonNode swapped = live.get("exercises").get(2);
        assertThat(swapped.get("name").stringValue()).isEqualTo("Machine decline press");
        assertThat(swapped.get("swapped").booleanValue()).isTrue();
        assertThat(swapped.get("sets")).hasSize(2);

        // Add an exercise that wasn't planned.
        live = api.body(api.post(
                "/api/v1/workouts/" + id + "/exercises",
                f.user.accessToken(),
                Map.of("exerciseId", f.id("Leg press"), "sets", 2, "ord", 1)));
        assertThat(strings(live.get("exercises"), "name").get(1)).isEqualTo("Leg press");
        assertThat(live.get("exercises").get(1).get("unplanned").booleanValue()).isTrue();
        JsonNode template = api.body(api.get("/api/v1/blocks", f.user.accessToken()))
                .get("blocks")
                .get(0)
                .get("sessions")
                .get(0);
        assertThat(strings(template.get("exercises"), "exerciseName"))
                .contains("Cable flies flat")
                .doesNotContain("Leg press");

        // Edit and remove sets.
        String setId = live.get("exercises").get(0).get("sets").get(1).get("id").stringValue();
        live = api.body(api.patch("/api/v1/sets/" + setId, f.user.accessToken(), Map.of("reps", 8)));
        assertThat(live.get("volume").decimalValue()).isEqualByComparingTo("1505.6");

        // Effort is optional, stored as RPE, kept by other changes and can be taken off (FR-TRN-12).
        live = api.body(api.patch("/api/v1/sets/" + setId, f.user.accessToken(), Map.of("rpe", 8.5)));
        assertThat(live.get("exercises").get(0).get("sets").get(1).get("rpe").decimalValue())
                .isEqualByComparingTo("8.5");
        live = api.body(api.patch("/api/v1/sets/" + setId, f.user.accessToken(), Map.of("reps", 8)));
        assertThat(live.get("exercises").get(0).get("sets").get(1).get("rpe").decimalValue())
                .isEqualByComparingTo("8.5");
        live = api.body(api.patch("/api/v1/sets/" + setId, f.user.accessToken(), Map.of("clearRpe", true)));
        assertThat(live.get("exercises").get(0).get("sets").get(1).get("rpe").isNull())
                .isTrue();
        live = api.body(api.delete("/api/v1/sets/" + setId, f.user.accessToken(), null));
        assertThat(live.get("volume").decimalValue()).isEqualByComparingTo("720");
    }

    @Test
    void bodyweightRulesCountYourBodyweightAndSaveIt() {
        TrainingFixture f = TrainingFixture.library(api);
        JsonNode block = f.createBlock("Block 4");
        SessionLog log = new SessionLog(f);
        JsonNode live =
                log.start(block.get("sessions").get(1).get("id").stringValue(), 1, now.minus(Duration.ofMinutes(5)));
        String id = live.get("id").stringValue();
        String pullUps = live.get("exercises").get(2).get("id").stringValue();

        assertThat(api.post(
                        "/api/v1/workouts/" + id + "/sets",
                        f.user.accessToken(),
                        Map.of("workoutExerciseId", pullUps, "setNo", 1, "loadEntered", 30, "reps", 8)))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

        live = log.set(live, 2, 1, s("30", 8), Map.of("bodyweightKg", 100));
        JsonNode set = live.get("exercises").get(2).get("sets").get(0);
        assertThat(set.get("loadCounted").decimalValue()).isEqualByComparingTo("70");
        assertThat(set.get("bodyweightUsed").decimalValue()).isEqualByComparingTo("100");

        // With a weigh-in for the day, the app needn't send it.
        assertThat(api.post(
                        "/api/v1/entries",
                        f.user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "MEASUREMENT",
                                        "occurredOn",
                                        live.get("occurredOn").stringValue(),
                                        "measurement",
                                        Map.of("typeKey", "weight", "value", 98.5))))))
                .hasStatus(HttpStatus.CREATED);
        live = log.set(live, 2, 2, s("30", 7));
        assertThat(live.get("exercises")
                        .get(2)
                        .get("sets")
                        .get(1)
                        .get("loadCounted")
                        .decimalValue())
                .isEqualByComparingTo("68.5");
    }

    @Test
    void replayingAnOfflineSessionDoesntDuplicateAnything() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = pushTemplate(f.createBlock("Block 4"));
        String sessionId = java.util.UUID.randomUUID().toString();
        Map<String, Object> start = Map.of(
                "id",
                sessionId,
                "sessionTemplateId",
                push,
                "weekNo",
                1,
                "startedAt",
                now.minus(Duration.ofHours(3)).toString());

        JsonNode live = api.body(api.post("/api/v1/workouts", f.user.accessToken(), start));
        JsonNode again = api.body(api.post("/api/v1/workouts", f.user.accessToken(), start));
        assertThat(again.get("id").stringValue()).isEqualTo(sessionId);
        Map<String, Object> set = Map.of(
                "id",
                java.util.UUID.randomUUID().toString(),
                "workoutExerciseId",
                live.get("exercises").get(0).get("id").stringValue(),
                "setNo",
                1,
                "loadEntered",
                "98.2",
                "reps",
                7,
                "completedAt",
                now.minus(Duration.ofHours(2)).toString());
        api.post("/api/v1/workouts/" + sessionId + "/sets", f.user.accessToken(), set);
        JsonNode replayed = api.body(api.post("/api/v1/workouts/" + sessionId + "/sets", f.user.accessToken(), set));

        assertThat(replayed.get("setsDone").intValue()).isEqualTo(1);
        assertThat(replayed.get("volume").decimalValue()).isEqualByComparingTo("687.4");
        // A second session can't start while one is under way.
        assertThat(api.post("/api/v1/workouts", f.user.accessToken(), Map.of("sessionTemplateId", push, "weekNo", 1)))
                .hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void aSessionCanStartOfflineFromItsPreview() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = pushTemplate(f.createBlock("Block 4"));
        new SessionLog(f).session(push, 1, now.minus(Duration.ofDays(7)), PUSH_WEEK_1);

        JsonNode preview = api.body(
                api.get("/api/v1/training/preview?sessionTemplateId=" + push + "&weekNo=2", f.user.accessToken()));

        assertThat(preview.get("weekNo").intValue()).isEqualTo(2);
        assertThat(preview.get("exercises")
                        .get(0)
                        .get("sets")
                        .get(0)
                        .get("suggestion")
                        .get("load")
                        .isNull())
                .as("the preview carries the suggested weights")
                .isFalse();
        assertThat(api.body(api.get("/api/v1/training/next", f.user.accessToken()))
                        .get("activeWorkoutId")
                        .isNull())
                .as("nothing was started")
                .isTrue();

        // The phone starts it with ids of its own, and logs a set before the start reaches the server.
        int count = preview.get("exercises").size();
        java.util.List<String> ids = java.util.stream.IntStream.range(0, count)
                .mapToObj(i -> java.util.UUID.randomUUID().toString())
                .toList();
        String sessionId = java.util.UUID.randomUUID().toString();
        assertThat(api.post(
                        "/api/v1/workouts",
                        f.user.accessToken(),
                        Map.of("id", sessionId, "sessionTemplateId", push, "exerciseIds", ids.subList(0, 1))))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        JsonNode live = api.body(api.post(
                "/api/v1/workouts",
                f.user.accessToken(),
                Map.of("id", sessionId, "sessionTemplateId", push, "weekNo", 2, "exerciseIds", ids)));
        assertThat(live.get("exercises").get(0).get("id").stringValue()).isEqualTo(ids.get(0));
        JsonNode logged = api.body(api.post(
                "/api/v1/workouts/" + sessionId + "/sets",
                f.user.accessToken(),
                Map.of(
                        "id",
                        java.util.UUID.randomUUID().toString(),
                        "workoutExerciseId",
                        ids.get(0),
                        "setNo",
                        1,
                        "loadEntered",
                        "100",
                        "reps",
                        8)));
        assertThat(logged.get("setsDone").intValue()).isEqualTo(1);
    }

    @Test
    void sessionsCanBeBackDatedAndDiscarded() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = pushTemplate(f.createBlock("Block 4"));
        JsonNode done = new SessionLog(f).session(push, 1, Instant.parse("2026-11-20T07:00:00Z"), PUSH_WEEK_1);

        // 7 am UTC is 6 pm in Sydney.
        assertThat(done.get("occurredOn").stringValue()).isEqualTo("2026-11-20");
        String id = done.get("id").stringValue();
        assertThat(api.delete("/api/v1/workouts/" + id, f.user.accessToken(), null))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(api.get("/api/v1/workouts/" + id, f.user.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
        // Its activity entry goes with it.
        assertThat(activityEntry(f, done.get("summary").get("activityEntryId").stringValue())
                        .get("deleted")
                        .booleanValue())
                .isTrue();
    }

    @Test
    void changingAWeightRuleCanRecountPastSets() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = pushTemplate(f.createBlock("Block 4"));
        JsonNode done = new SessionLog(f).session(push, 1, now.minus(Duration.ofDays(1)), PUSH_WEEK_1);
        String flies = f.id("Cable flies flat");

        api.patch(
                "/api/v1/exercises/" + flies,
                f.user.accessToken(),
                Map.of("weightRule", "DUMBBELL_PAIR", "recalculatePastSets", false));
        assertThat(api.body(api.get("/api/v1/workouts/" + done.get("id").stringValue(), f.user.accessToken()))
                        .get("volume")
                        .decimalValue())
                .isEqualByComparingTo("5235.4");

        api.patch(
                "/api/v1/exercises/" + flies,
                f.user.accessToken(),
                Map.of("weightRule", "EACH_SIDE", "recalculatePastSets", true));
        JsonNode recounted =
                api.body(api.get("/api/v1/workouts/" + done.get("id").stringValue(), f.user.accessToken()));
        assertThat(recounted.get("volume").decimalValue()).isEqualByComparingTo("5866.4");
        assertThat(recounted
                        .get("exercises")
                        .get(2)
                        .get("sets")
                        .get(0)
                        .get("loadCounted")
                        .decimalValue())
                .isEqualByComparingTo("42");
        assertThat(api.body(api.delete("/api/v1/exercises/" + flies, f.user.accessToken(), null))
                        .get("archived")
                        .booleanValue())
                .isTrue();
    }

    private static String pushTemplate(JsonNode block) {
        return block.get("sessions").get(0).get("id").stringValue();
    }

    private static String lastWeek(JsonNode row) {
        JsonNode last = row.get("last");
        return last.get("loadEntered").decimalValue().setScale(2) + " × "
                + last.get("reps").intValue();
    }

    @Test
    void aSetThatFallsShortLightensTheNextUnlessAdjustingIsSwitchedOff() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = pushTemplate(f.createBlock("Block 4"));
        SessionLog log = new SessionLog(f);
        log.session(push, 2, now.minus(Duration.ofDays(7)), PUSH_WEEK_2);

        // Set 1 at 98.2 × 8, so set 2 is suggested 98.2 × 8. It comes in at 5, three short.
        JsonNode live = log.start(push, 3, now.minus(Duration.ofMinutes(20)));
        live = log.set(live, 0, 1, s("98.2", 8));
        assertThat(suggested(live.get("exercises").get(0).get("sets").get(1))).isEqualTo("98.20 × 8");
        live = log.set(live, 0, 2, s("98.2", 5));

        // On (the default): set 3 is a step lighter.
        JsonNode setThree = live.get("exercises").get(0).get("sets").get(2);
        assertThat(setThree.get("suggestion").get("load").decimalValue()).isLessThan(new java.math.BigDecimal("98.2"));

        // Switched off mid-session: set 3 keeps the weight just used.
        assertThat(api.patch("/api/v1/settings", f.user.accessToken(), Map.of("training.autoAdjust", false)))
                .hasStatusOk();
        JsonNode again = api.body(api.get("/api/v1/workouts/" + live.get("id").stringValue(), f.user.accessToken()));
        assertThat(suggested(again.get("exercises").get(0).get("sets").get(2))).isEqualTo("98.20 × 5");
    }

    private static String suggested(JsonNode row) {
        JsonNode s = row.get("suggestion");
        return s.get("load").decimalValue().setScale(2) + " × " + s.get("reps").intValue();
    }

    private JsonNode activityEntry(TrainingFixture f, String id) {
        return api.body(api.get("/api/v1/entries/" + id, f.user.accessToken()));
    }
}
