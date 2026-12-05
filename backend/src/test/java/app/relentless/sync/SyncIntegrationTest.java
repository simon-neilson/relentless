package app.relentless.sync;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.common.crypto.SealedValues;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/**
 * Health Connect sync end to end (FR-DEV-02 to FR-DEV-09): dedupe through external_ref, the overlap
 * rules, sync status, disconnecting. Entries and their history are the real ones (M4); workouts and
 * overrides are in-memory stand-ins until M7 and M4's overrides land.
 */
class SyncIntegrationTest extends IntegrationTest {

    private static final String SYNC = "/api/v1/sync/health-connect";
    private static final String STATUS = "/api/v1/sync/status";
    private static final ZoneId SYDNEY = ZoneId.of("Australia/Sydney");
    private static final String SAMSUNG = "com.sec.android.app.shealth";

    @Autowired
    private SealedValues sealed;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private RowLevelSecurity rowLevelSecurity;

    @Autowired
    private GetSyncStatusTool tool;

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    // --- Dedupe (FR-DEV-04) ---

    @Test
    void sendingTheSameRecordsAgainChangesNothing() {
        TestUser user = consentedUser();
        Map<String, Object> batch = batch(
                "measurements", List.of(weight("w-1", "v1", now.minus(Duration.ofHours(2)), 101.4)),
                "sleep", List.of(sleep("s-1", "v1", now.minus(Duration.ofHours(10)), now.minus(Duration.ofHours(2)))),
                "exercises",
                        List.of(exercise("e-1", "v1", now.minus(Duration.ofHours(5)), now.minus(Duration.ofHours(4)))));

        JsonNode first = sync(user, batch);
        JsonNode second = sync(user, batch);

        assertThat(first.get("created").intValue()).isEqualTo(3);
        assertThat(second.get("created").intValue()).isZero();
        assertThat(second.get("updated").intValue()).isZero();
        assertThat(second.get("unchanged").intValue()).isEqualTo(3);
        assertThat(entries(user)).hasSize(2);
        assertThat(entries(user))
                .allSatisfy(
                        entry -> assertThat(entry.get("source").stringValue()).isEqualTo("HEALTH_CONNECT"));
        assertThat(entries(user))
                .filteredOn(entry -> kindOf(entry).equals("activity"))
                .singleElement()
                .satisfies(entry ->
                        assertThat(entry.get("provenance").stringValue()).isEqualTo("PRECISE"));
        assertThat(count("sleep_session", user)).isEqualTo(1);
        assertThat(count("external_ref", user)).isEqualTo(3);
    }

    @Test
    void twoBatchesAtOnceBothLandAndStoreEachRecordOnce() throws Exception {
        // A background sync and one on opening the app can send the same new records together.
        TestUser user = consentedUser();
        Map<String, Object> batch = batch(
                "measurements", List.of(weight("w-1", "v1", now.minus(Duration.ofHours(2)), 101.4)),
                "exercises",
                        List.of(exercise("e-1", "v1", now.minus(Duration.ofHours(5)), now.minus(Duration.ofHours(4)))));

        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<JsonNode>> runs = pool.invokeAll(List.of(() -> sync(user, batch), () -> sync(user, batch)));
            int created = 0;
            for (Future<JsonNode> run : runs) {
                created += run.get().get("created").intValue();
            }
            assertThat(created).isEqualTo(2);
        }
        assertThat(entries(user)).hasSize(2);
        assertThat(count("external_ref", user)).isEqualTo(2);
    }

    @Test
    void whatRelentlessWroteToTheHubIsNeverReadBack() {
        TestUser user = consentedUser();
        Map<String, Object> own = new LinkedHashMap<>(
                exercise("own-1", "v1", now.minus(Duration.ofHours(5)), now.minus(Duration.ofHours(4))));
        own.put("dataOrigin", OwnRecords.ORIGIN);
        own.put("device", null);

        JsonNode result = sync(
                user,
                batch(
                        "exercises",
                        List.of(
                                own,
                                exercise(
                                        "e-1", "v1", now.minus(Duration.ofHours(3)), now.minus(Duration.ofHours(2))))));

        assertThat(result.get("created").intValue()).isEqualTo(1);
        assertThat(result.get("skipped").intValue()).isEqualTo(1);
        assertThat(entries(user)).hasSize(1);
        assertThat(count("external_ref", user)).isEqualTo(1);
    }

    @Test
    void aChangedRecordUpdatesWhatItBecameInPlace() {
        TestUser user = consentedUser();
        Instant at = now.minus(Duration.ofHours(2));
        sync(user, batch("measurements", List.of(weight("w-1", "v1", at, 101.4))));
        String id = entries(user).getFirst().get("id").stringValue();

        JsonNode result = sync(user, batch("measurements", List.of(weight("w-1", "v2", at, 100.9))));

        assertThat(result.get("updated").intValue()).isEqualTo(1);
        // Same id, so an override pointing at the reading survives the re-sync (FR-HIST-04).
        assertThat(entries(user)).singleElement().satisfies(entry -> {
            assertThat(entry.get("id").stringValue()).isEqualTo(id);
            assertThat(entry.get("measurement").get("value").decimalValue()).isEqualByComparingTo("100.9");
        });
    }

    @Test
    void aRecordDeletedInSamsungHealthIsDeletedHereToo() {
        TestUser user = consentedUser();
        sync(
                user,
                batch(
                        "measurements", List.of(weight("w-1", "v1", now.minus(Duration.ofHours(2)), 101.4)),
                        "sleep",
                                List.of(sleep(
                                        "s-1",
                                        "v1",
                                        now.minus(Duration.ofHours(10)),
                                        now.minus(Duration.ofHours(2))))));

        JsonNode result = sync(
                user,
                batch(
                        "deletions",
                        List.of(
                                Map.of("externalId", "w-1"),
                                Map.of("externalId", "s-1"),
                                Map.of("externalId", "never-seen"))));

        assertThat(result.get("deleted").intValue()).isEqualTo(2);
        assertThat(entries(user)).isEmpty();
        assertThat(count("sleep_session", user)).isZero();
        assertThat(count("external_ref", user)).isZero();
    }

    @Test
    void sleepIsStoredOnTheDayItEndedWithItsStages() {
        TestUser user = consentedUser();
        Instant start = LocalDate.of(2026, 11, 27).atTime(22, 30).atZone(SYDNEY).toInstant();
        Instant end = start.plus(Duration.ofHours(8));

        sync(user, batch("sleep", List.of(sleep("s-1", "v1", start, end))));

        Map<String, Object> row = ownerJdbc()
                .queryForMap(
                        "select occurred_on, stages, data_origin from app.sleep_session where user_id = ?", user.id());
        assertThat(row.get("occurred_on").toString()).isEqualTo("2026-11-28");
        // The stages are sealed with the person's key (FR-KEY-01); the summaries read them back.
        byte[] stages = (byte[]) row.get("stages");
        assertThat(stages[0]).isEqualTo((byte) 1);
        assertThat(new String(stages, java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain("deep");
        assertThat(row.get("data_origin")).isEqualTo(SAMSUNG);
    }

    // --- Daily totals and active calories (FR-DEV-06) ---

    @Test
    void dailyTotalsBecomeOneEntryWithActiveWorkedOutFromTotalMinusBasal() {
        TestUser user = consentedUser();
        LocalDate yesterday = LocalDate.now(SYDNEY).minusDays(1);
        Instant morning = yesterday.atTime(6, 0).atZone(SYDNEY).toInstant();
        Map<String, Object> bmr =
                measurement("basalMetabolicRate", "b-1", "v1", morning.minus(Duration.ofDays(3)), 2100);
        Map<String, Object> day = day(yesterday, 9_000, 2_900.0);

        JsonNode first = sync(user, batch("measurements", List.of(bmr), "days", List.of(day)));

        assertThat(first.get("created").intValue()).isEqualTo(2);
        JsonNode entry = deviceDay(user);
        assertThat(entry.get("occurredOn").stringValue()).isEqualTo(yesterday.toString());
        assertThat(entry.get("activity").get("type").stringValue()).isEqualTo("device_day");
        assertThat(entry.get("activity").get("steps").intValue()).isEqualTo(9_000);
        // The hours are kept beside the entry, and come back with the day's summary.
        JsonNode summary = api.body(
                        api.get("/api/v1/sync/daily?from=" + yesterday + "&to=" + yesterday, user.accessToken()))
                .get("days")
                .get(0);
        assertThat(summary.get("stepsByHour")).hasSize(24);
        assertThat(summary.get("stepsByHour").get(10).intValue()).isEqualTo(375);
        assertThat(entry.get("activity").get("activeKcal").decimalValue()).isEqualByComparingTo("800");
        assertThat(entry.get("activity").get("sourceApp").stringValue())
                .isEqualTo(SAMSUNG + ",com.google.android.apps.healthdata");
        // How the figure was worked out is shown with it.
        assertThat(entry.get("assumptions").valueStream().map(JsonNode::stringValue))
                .containsExactly(
                        "Total calories 2,900 kcal", "Active calories are total minus the basal metabolic rate record");

        // The same totals again: nothing to do.
        assertThat(sync(user, batch("days", List.of(day))).get("unchanged").intValue())
                .isEqualTo(1);

        // A new BMR record works the day out again, in place.
        sync(user, batch("measurements", List.of(measurement("basalMetabolicRate", "b-2", "v1", morning, 2000))));
        JsonNode again = sync(user, batch("days", List.of(day)));
        assertThat(again.get("updated").intValue()).isEqualTo(1);
        assertThat(deviceDay(user).get("id")).isEqualTo(entry.get("id"));
        assertThat(deviceDay(user).get("activity").get("activeKcal").decimalValue())
                .isEqualByComparingTo("900");
    }

    @Test
    void withNoBmrRecordActiveIsTotalMinusTheEnginesEstimateFromTheDaysBefore() {
        TestUser user = consentedUser();
        api.patch("/api/v1/settings", user.accessToken(), Map.of("bmr.startKcal", 2000));
        LocalDate yesterday = LocalDate.now(SYDNEY).minusDays(1);
        logByHand(
                user,
                Map.of(
                        "kind",
                        "FOOD",
                        "occurredOn",
                        yesterday.minusDays(2).toString(),
                        "description",
                        "porridge",
                        "food",
                        Map.of("kcal", 400)));

        sync(user, batch("days", List.of(day(yesterday, 9_000, 2_900.0))));

        JsonNode entry = deviceDay(user);
        assertThat(entry.get("activity").get("activeKcal").decimalValue()).isPositive();
        assertThat(entry.get("assumptions").valueStream().map(JsonNode::stringValue))
                .contains("Active calories are total minus your resting burn");
    }

    @Test
    void deviceStepsReplaceChatStepsAndOverridesSurviveResyncs() {
        TestUser user = consentedUser();
        LocalDate yesterday = LocalDate.now(SYDNEY).minusDays(1);
        logByHand(
                user,
                Map.of(
                        "kind",
                        "ACTIVITY",
                        "occurredOn",
                        yesterday.toString(),
                        "description",
                        "Walk to the shops",
                        "activity",
                        Map.of("type", "walk", "steps", 3_000, "activeKcal", 250)));
        sync(user, batch("days", List.of(day(yesterday, 6_000, null))));

        JsonNode plain = effective(user, yesterday);
        assertThat(plain.get("steps").get("value").intValue()).isEqualTo(6_000);
        assertThat(plain.get("steps").get("logged").intValue()).isEqualTo(3_000);
        // No device active calories without a total, so deviceWhenAvailable uses what was logged.
        assertThat(plain.get("activeKcal").get("value").intValue()).isEqualTo(250);

        // "Add 4,000 steps, the watch was in the golf bag."
        MvcTestResult added = api.post(
                "/api/v1/overrides",
                user.accessToken(),
                Map.of(
                        "date", yesterday.toString(),
                        "metric", "STEPS",
                        "mode", "ADD",
                        "value", 4_000,
                        "reason", "Watch was in the golf bag"));
        assertThat(added).hasStatus(HttpStatus.CREATED);
        assertThat(effective(user, yesterday).get("steps").get("value").intValue())
                .isEqualTo(10_000);

        // The override survives a re-sync with a new total; removing it brings the device value back.
        sync(user, batch("days", List.of(day(yesterday, 6_500, null))));
        assertThat(effective(user, yesterday).get("steps").get("value").intValue())
                .isEqualTo(10_500);
        String overrideId = api.body(added).get("override").get("id").stringValue();
        assertThat(api.delete("/api/v1/overrides/" + overrideId, user.accessToken(), null))
                .hasStatusOk();
        assertThat(effective(user, yesterday).get("steps").get("value").intValue())
                .isEqualTo(6_500);
    }

    @Test
    void aWatchSessionsCaloriesAreNotCountedTwice() {
        TestUser user = consentedUser();
        LocalDate yesterday = LocalDate.now(SYDNEY).minusDays(1);
        Instant morning = yesterday.atTime(6, 0).atZone(SYDNEY).toInstant();
        Instant gym = yesterday.atTime(9, 0).atZone(SYDNEY).toInstant();
        sync(
                user,
                batch(
                        "measurements", List.of(measurement("basalMetabolicRate", "b-1", "v1", morning, 2400)),
                        "days", List.of(day(yesterday, 9_000, 3_000.0)),
                        "exercises", List.of(exercise("e-1", "v1", gym, gym.plus(Duration.ofHours(1))))));

        // The day's 600 (3,000 less 2,400) already has the session's 300 in it.
        assertThat(effective(user, yesterday).get("activeKcal").get("device").intValue())
                .isEqualTo(600);
        assertThat(entries(user).stream().filter(e -> "strength_training".equals(activityType(e))))
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.get("activity").get("activeKcal").isNull()).isTrue();
                    assertThat(e.get("assumptions").valueStream().map(JsonNode::stringValue))
                            .contains("Active calories 300 kcal, counted in the day's total");
                });
    }

    // --- Measurement merge (FR-DEV-06) ---

    @Test
    void aReadingLoggedByHandMergesWithTheMatchingDeviceReading() {
        TestUser user = consentedUser();
        Instant at = now.minus(Duration.ofHours(3));
        String typed = logMeasurementByHand(user, "weight", at, 101.4, null);

        JsonNode result = sync(
                user,
                batch(
                        "measurements",
                        List.of(
                                weight("w-1", "v1", at.plus(Duration.ofMinutes(10)), 101.3),
                                // Too far from the typed reading to be the same one.
                                weight(
                                        "w-2",
                                        "v1",
                                        at.plus(Duration.ofMinutes(10)).plusSeconds(1),
                                        103.0))));

        assertThat(result.get("merged").intValue()).isEqualTo(1);
        assertThat(result.get("created").intValue()).isEqualTo(1);
        assertThat(entries(user)).hasSize(2);
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select entity_id from app.external_ref where user_id = ? and external_id = 'w-1'",
                                UUID.class,
                                user.id()))
                .hasToString(typed);

        // Deleting the device reading leaves the one typed by hand.
        sync(user, batch("deletions", List.of(Map.of("externalId", "w-1"))));
        assertThat(entries(user)).extracting(e -> e.get("id").stringValue()).contains(typed);
    }

    @Test
    void bloodPressureMergesOnlyWhenBothNumbersMatch() {
        TestUser user = consentedUser();
        Instant at = now.minus(Duration.ofHours(1));
        logMeasurementByHand(user, "blood_pressure", at, 128, 82.0);

        Map<String, Object> close = measurement("bloodPressure", "bp-1", "v1", at.plus(Duration.ofMinutes(5)), 126);
        close.put("value2", 84.0);
        Map<String, Object> apart = measurement("bloodPressure", "bp-2", "v1", at.plus(Duration.ofMinutes(5)), 127);
        apart.put("value2", 95.0);

        JsonNode result = sync(user, batch("measurements", List.of(close, apart)));

        assertThat(result.get("merged").intValue()).isEqualTo(1);
        assertThat(result.get("created").intValue()).isEqualTo(1);
    }

    // --- Exercise linking (FR-DEV-06) ---

    @Test
    void aWatchSessionOverlappingALoggedWorkoutAttachesToIt() {
        TestUser user = consentedUser();
        Instant start = now.minus(Duration.ofHours(3));
        String workout = workout(user, start, start.plus(Duration.ofMinutes(60)));
        sync(user, bmr(start));

        JsonNode result = sync(
                user,
                batch(
                        "exercises",
                        List.of(
                                exercise(
                                        "e-gym",
                                        "v1",
                                        start.plus(Duration.ofMinutes(5)),
                                        start.plus(Duration.ofMinutes(65))),
                                // A walk the next morning stays an activity of its own.
                                exercise(
                                        "e-walk",
                                        "v1",
                                        start.plus(Duration.ofHours(1)).plus(Duration.ofMinutes(30)),
                                        start.plus(Duration.ofHours(2))))));

        assertThat(result.get("attached").intValue()).isEqualTo(1);
        assertThat(result.get("created").intValue()).isEqualTo(1);
        // The session's whole 400 total, resting included, on the workout and its entry (SPEC §5.4).
        JsonNode summary = workoutSummary(user, workout);
        assertThat(summary.get("activeKcal").intValue()).isEqualTo(400);
        assertThat(summary.get("kcalSource").stringValue()).isEqualTo("WATCH");
        assertThat(gymEntry(user).get("activity").get("activeKcal").intValue()).isEqualTo(400);
        assertThat(gymEntry(user).get("provenance").stringValue()).isEqualTo("PRECISE");
        assertThat(entries(user).stream().filter(e -> !"measurement".equals(kindOf(e)) && !isWorkout(e)))
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.get("description").stringValue()).isEqualTo("Strength training");
                    assertThat(e.get("activity").get("type").stringValue()).isEqualTo("strength_training");
                    assertThat(e.get("activity").get("durationMin").intValue()).isEqualTo(30);
                    assertThat(e.get("assumptions").valueStream().map(JsonNode::stringValue))
                            .contains("Heart rate average 128, range 70 to 161 bpm");
                });

        // The watch session deleted: the workout goes back to an estimate.
        sync(user, batch("deletions", List.of(Map.of("externalId", "e-gym"))));
        assertThat(workoutSummary(user, workout).get("kcalSource").stringValue())
                .isEqualTo("DEFAULT");
    }

    @Test
    void aWorkoutFinishedAfterItsWatchSessionSyncedTakesItOver() {
        TestUser user = consentedUser();
        Instant start = now.minus(Duration.ofHours(3));
        sync(user, bmr(start));
        String workout = startWorkout(user, start);
        Map<String, Object> gym =
                exercise("e-gym", "v1", start.plus(Duration.ofMinutes(5)), start.plus(Duration.ofMinutes(65)));

        // Synced while the workout was still going: an activity of its own, for now.
        assertThat(sync(user, batch("exercises", List.of(gym))).get("created").intValue())
                .isEqualTo(1);
        assertThat(entries(user).stream()
                        .filter(e ->
                                "Strength training".equals(e.get("description").stringValue())))
                .hasSize(1);

        finishWorkout(user, workout, start.plus(Duration.ofMinutes(60)));

        // The workout took it over: its calories, and no second activity.
        JsonNode summary = workoutSummary(user, workout);
        assertThat(summary.get("kcalSource").stringValue()).isEqualTo("WATCH");
        assertThat(summary.get("activeKcal").intValue()).isEqualTo(400);
        assertThat(entries(user).stream().filter(e -> !"measurement".equals(kindOf(e))))
                .singleElement()
                .satisfies(e -> assertThat(isWorkout(e)).isTrue());
        // The same record again changes nothing, and a new version updates the workout.
        assertThat(sync(user, batch("exercises", List.of(gym))).get("unchanged").intValue())
                .isEqualTo(1);
        Map<String, Object> longer = new java.util.HashMap<>(gym);
        longer.put("version", "v2");
        longer.put("totalKcal", 500.0);
        assertThat(sync(user, batch("exercises", List.of(longer)))
                        .get("updated")
                        .intValue())
                .isEqualTo(1);
        assertThat(workoutSummary(user, workout).get("activeKcal").intValue()).isEqualTo(500);
        assertThat(gymEntry(user).get("activity").get("activeKcal").intValue()).isEqualTo(500);
    }

    @Test
    void typesSwitchedOffAreSkippedAndNutritionIsNeverImported() {
        TestUser user = consentedUser();
        assertThat(api.patch("/api/v1/sync/types/weight", user.accessToken(), Map.of("enabled", false)))
                .hasStatusOk();

        JsonNode result =
                sync(user, batch("measurements", List.of(weight("w-1", "v1", now.minus(Duration.ofHours(1)), 99.0))));

        assertThat(result.get("skipped").intValue()).isEqualTo(1);
        assertThat(entries(user)).isEmpty();
        assertThat(api.patch("/api/v1/sync/types/nutrition", user.accessToken(), Map.of("enabled", true)))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(api.patch("/api/v1/sync/types/mood", user.accessToken(), Map.of("enabled", true)))
                .hasStatus(HttpStatus.NOT_FOUND);
        // Back to the default.
        Map<String, Object> reset = new LinkedHashMap<>();
        reset.put("enabled", null);
        JsonNode status = api.body(api.patch("/api/v1/sync/types/weight", user.accessToken(), reset));
        assertThat(type(status, "weight").get("enabled").booleanValue()).isTrue();
    }

    // --- History (FR-HIST-01, FR-HIST-02) ---

    @Test
    void aSyncIsInTheHistoryAndCanBeUndone() {
        TestUser user = consentedUser();
        Map<String, Object> batch = batch(
                "measurements", List.of(weight("w-1", "v1", now.minus(Duration.ofHours(2)), 101.4)),
                "sleep", List.of(sleep("s-1", "v1", now.minus(Duration.ofHours(10)), now.minus(Duration.ofHours(2)))));
        sync(user, batch);

        JsonNode history = api.body(api.get("/api/v1/history", user.accessToken()));
        List<JsonNode> syncs = history.get("changesets")
                .valueStream()
                .filter(c -> c.get("origin").stringValue().equals("SYNC"))
                .toList();
        assertThat(syncs).hasSize(2);
        for (JsonNode changeset : syncs) {
            assertThat(api.post(
                            "/api/v1/changesets/" + changeset.get("id").stringValue() + "/undo",
                            user.accessToken(),
                            Map.of()))
                    .hasStatusOk();
        }

        assertThat(entries(user)).isEmpty();
        assertThat(count("sleep_session", user)).isZero();
        // Sending the same records again doesn't bring them back: the undo stands.
        assertThat(sync(user, batch).get("unchanged").intValue()).isEqualTo(2);
        assertThat(entries(user)).isEmpty();
    }

    @Test
    void theDaysSyncsShareOneChangesetWithOneRevisionPerEntity() {
        TestUser user = consentedUser();
        Instant at = now.minus(Duration.ofHours(2));
        sync(user, batch("measurements", List.of(weight("w-1", "v1", at, 101.4))));
        sync(user, batch("measurements", List.of(weight("w-1", "v2", at, 101.2))));
        sync(user, batch("measurements", List.of(weight("w-1", "v3", at, 101.0))));

        List<JsonNode> syncs = syncChangesets(user);
        assertThat(syncs).hasSize(1);
        assertThat(count("entity_revision", user)).isEqualTo(1);
        assertThat(entries(user)).hasSize(1);

        // Undo still takes the whole day's sync back.
        assertThat(api.post(
                        "/api/v1/changesets/" + syncs.get(0).get("id").stringValue() + "/undo",
                        user.accessToken(),
                        Map.of()))
                .hasStatusOk();
        assertThat(entries(user)).isEmpty();
    }

    @Test
    void aChangeOfTheirOwnBetweenSyncsStartsANewSyncChangeset() {
        TestUser user = consentedUser();
        Instant at = now.minus(Duration.ofHours(2));
        sync(user, batch("measurements", List.of(weight("w-1", "v1", at, 101.4))));
        logByHand(
                user,
                Map.of(
                        "kind",
                        "ACTIVITY",
                        "occurredOn",
                        LocalDate.now(SYDNEY).toString(),
                        "description",
                        "Walk to the shops",
                        "activity",
                        Map.of("type", "walk", "steps", 3_000, "activeKcal", 250)));
        sync(user, batch("measurements", List.of(weight("w-1", "v2", at, 101.2))));

        assertThat(syncChangesets(user)).hasSize(2);
    }

    private List<JsonNode> syncChangesets(TestUser user) {
        return api.body(api.get("/api/v1/history", user.accessToken()))
                .get("changesets")
                .valueStream()
                .filter(c -> c.get("origin").stringValue().equals("SYNC"))
                .toList();
    }

    // --- Heart rate ---

    @Test
    void rawHeartRateIsKeptOnlyForTheRetentionPeriod() {
        TestUser user = consentedUser();
        LocalDate today = LocalDate.now(SYDNEY);
        Map<String, Object> summary = Map.of(
                "date",
                today.toString(),
                "minBpm",
                52,
                "avgBpm",
                71.26,
                "maxBpm",
                148,
                "samples",
                1200,
                "lastSampleAt",
                now.minus(Duration.ofMinutes(20)).toString());

        sync(
                user,
                batch(
                        "heartRateDays", List.of(summary),
                        "heartRateSamples",
                                List.of(
                                        Map.of(
                                                "at",
                                                now.minus(Duration.ofDays(40)).toString(),
                                                "bpm",
                                                60),
                                        Map.of(
                                                "at",
                                                now.minus(Duration.ofHours(1)).toString(),
                                                "bpm",
                                                72)),
                        "measurements", List.of(measurement("restingHeartRate", "r-1", "v1", earlyToday(), 54))));

        assertThat(count("hr_sample_day", user)).isEqualTo(1);
        Map<String, Object> day = ownerJdbc().queryForMap("select * from app.hr_daily where user_id = ?", user.id());
        assertThat(((byte[]) day.get("avg_bpm"))[0]).isEqualTo((byte) 1);
        new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
            rowLevelSecurity.bindUser(user.id());
            assertThat(sealed.decimal(user.id(), "hr_daily.avg_bpm", day.get("avg_bpm")))
                    .isEqualByComparingTo("71.3");
            assertThat(sealed.integer(user.id(), "hr_daily.resting_bpm", day.get("resting_bpm")))
                    .isEqualTo(54);
        });

        // Keeping none sweeps out what was kept.
        api.patch("/api/v1/settings", user.accessToken(), Map.of("sync.hrRawRetentionDays", 0));
        sync(user, batch("heartRateSamples", List.of(Map.of("at", now.toString(), "bpm", 80))));
        assertThat(count("hr_sample_day", user)).isZero();
    }

    @Test
    void sleepAndHeartRateComeBackAsDailySummaries() {
        TestUser user = consentedUser();
        // The stats windows end on the user's day, which before the cutoff hour is still yesterday.
        // At midnight, so "today" here is today's date in Sydney at any hour CI runs.
        api.patch("/api/v1/settings", user.accessToken(), Map.of("day.cutoffHour", 0));
        LocalDate today = LocalDate.now(SYDNEY);
        Instant bed = today.minusDays(1).atTime(22, 0).atZone(SYDNEY).toInstant();
        Map<String, Object> night = batch(
                "externalId",
                "s-1",
                "version",
                "v1",
                "startAt",
                bed.toString(),
                "endAt",
                bed.plus(Duration.ofHours(8)).toString(),
                "stages",
                List.of(
                        stage("light", bed, 180),
                        stage("deep", bed.plus(Duration.ofMinutes(180)), 90),
                        stage("awake", bed.plus(Duration.ofMinutes(270)), 30),
                        stage("rem", bed.plus(Duration.ofMinutes(300)), 180)));
        sync(
                user,
                batch(
                        "sleep", List.of(night),
                        "heartRateDays",
                                List.of(Map.of(
                                        "date",
                                        today.toString(),
                                        "minBpm",
                                        51,
                                        "avgBpm",
                                        68.4,
                                        "maxBpm",
                                        150,
                                        "samples",
                                        900)),
                        "heartRateSamples",
                                List.of(Map.of(
                                        "at", now.minus(Duration.ofHours(1)).toString(), "bpm", 72)),
                        "measurements", List.of(measurement("restingHeartRate", "r-1", "v1", earlyToday(), 53))));

        MvcTestResult result =
                api.get("/api/v1/sync/daily?from=" + today.minusDays(3) + "&to=" + today, user.accessToken());
        assertThat(result).hasStatusOk();
        JsonNode day = api.body(result).get("days").get(0);

        assertThat(day.get("date").stringValue()).isEqualTo(today.toString());
        JsonNode sleep = day.get("sleep");
        assertThat(sleep.get("sessions").intValue()).isEqualTo(1);
        assertThat(sleep.get("inBedMinutes").intValue()).isEqualTo(480);
        // Everything but the half hour awake.
        assertThat(sleep.get("asleepMinutes").intValue()).isEqualTo(450);
        assertThat(sleep.get("deepMinutes").intValue()).isEqualTo(90);
        assertThat(sleep.get("remMinutes").intValue()).isEqualTo(180);
        assertThat(sleep.get("awakeMinutes").intValue()).isEqualTo(30);
        JsonNode heart = day.get("heartRate");
        assertThat(heart.get("avgBpm").doubleValue()).isEqualTo(68.4);
        assertThat(heart.get("restingBpm").intValue()).isEqualTo(53);
        assertThat(day.get("stepsByHour").isNull()).isTrue();
        // Summaries only: no raw samples.
        assertThat(api.text(result)).doesNotContain("\"bpm\"");

        // The same figures are stats metrics, for the sleep and heart-rate charts (FR-TRD-02).
        JsonNode asleep = api.body(api.get(
                "/api/v1/stats?metric=sleep.duration&window=last:3@" + today + "&aggregation=mean",
                user.accessToken()));
        assertThat(asleep.get("available").booleanValue()).isTrue();
        assertThat(asleep.get("unit").stringValue()).isEqualTo("h");
        assertThat(asleep.get("value").doubleValue()).isEqualTo(7.5);
        JsonNode deep = api.body(api.get(
                "/api/v1/stats?metric=sleep.deep&window=last:3@" + today + "&aggregation=sum", user.accessToken()));
        assertThat(deep.get("value").doubleValue()).isEqualTo(90);
        JsonNode resting = api.body(api.get(
                "/api/v1/stats?metric=heart.resting&window=last:3@" + today + "&aggregation=last", user.accessToken()));
        assertThat(resting.get("value").doubleValue()).isEqualTo(53);
        assertThat(resting.get("unit").stringValue()).isEqualTo("bpm");

        // Switched off, sleep isn't shown.
        api.patch("/api/v1/sync/types/sleep", user.accessToken(), Map.of("enabled", false));
        JsonNode off = api.body(
                        api.get("/api/v1/sync/daily?from=" + today.minusDays(3) + "&to=" + today, user.accessToken()))
                .get("days")
                .get(0);
        assertThat(off.get("sleep").isNull()).isTrue();
        assertThat(api.get("/api/v1/sync/daily?from=" + today + "&to=" + today.minusDays(1), user.accessToken()))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    private static Map<String, Object> stage(String stage, Instant start, int minutes) {
        return Map.of(
                "stage",
                stage,
                "startAt",
                start.toString(),
                "endAt",
                start.plus(Duration.ofMinutes(minutes)).toString());
    }

    // --- Sync status (FR-DEV-07, FR-DEV-09) ---

    @Test
    void statusTellsMissingDataFromTypesNobodyShares() {
        TestUser user = consentedUser();

        JsonNode fresh = status(user);
        assertThat(fresh.get("lastSyncedAt").isNull()).isTrue();
        assertThat(fresh.get("historyDays").intValue()).isEqualTo(365);
        assertThat(fresh.get("backgroundIntervalMinutes").intValue()).isEqualTo(180);
        assertThat(type(fresh, "steps").get("health").stringValue()).isEqualTo("NO_DATA");
        assertThat(type(fresh, "activeCalories").get("health").stringValue()).isEqualTo("WAITING");
        assertThat(type(fresh, "respiratoryRate").get("health").stringValue()).isEqualTo("OFF");
        assertThat(type(fresh, "heartRate").get("retentionDays").intValue()).isEqualTo(30);
        assertThat(fresh.get("syncedMeasurementTypes")).isEmpty();

        // Steps that stopped arriving five days ago: stale.
        LocalDate today = LocalDate.now(SYDNEY);
        sync(user, batch("days", List.of(dayAsOf(today.minusDays(5), 4_000, null))));
        assertThat(type(status(user), "steps").get("health").stringValue()).isEqualTo("STALE");

        sync(
                user,
                batch(
                        "days", List.of(dayAsOf(today, 1_200, null)),
                        "measurements", List.of(weight("w-1", "v1", now.minus(Duration.ofHours(1)), 99.0)),
                        "types",
                                List.of(
                                        report("steps", "token-1"),
                                        Map.of("recordType", "sleep", "error", "rate_limited"))));
        JsonNode status = status(user);
        JsonNode steps = type(status, "steps");
        assertThat(steps.get("health").stringValue()).isEqualTo("OK");
        assertThat(steps.get("count").intValue()).isEqualTo(2);
        assertThat(steps.get("countLast7Days").intValue()).isEqualTo(2);
        assertThat(steps.get("changeToken").stringValue()).isEqualTo("token-1");
        assertThat(steps.get("lastSyncedAt").isNull()).isFalse();
        assertThat(type(status, "sleep").get("health").stringValue()).isEqualTo("ERROR");
        assertThat(type(status, "sleep").get("lastError").stringValue()).isEqualTo("rate_limited");
        assertThat(status.get("lastSyncedAt").isNull()).isFalse();
        // No weigh-in reminder: weight arrives from the scale (FR-DEV-09).
        assertThat(status.get("syncedMeasurementTypes").valueStream().map(JsonNode::stringValue))
                .containsExactly("weight");

        GetSyncStatusTool.Result forCoach = tool.call(user.id());
        assertThat(forCoach.types())
                .extracting(GetSyncStatusTool.TypeLine::type)
                .doesNotContain("nutrition");
        assertThat(forCoach.types())
                .filteredOn(line -> line.type().equals("sleep"))
                .singleElement()
                .satisfies(line -> assertThat(line.status()).isEqualTo("error"));
    }

    @Test
    void aQuietTypeCanBeIgnoredUntilItsDataIsBack() {
        TestUser user = consentedUser();
        // Weighed daily for a week, then not for ten days: weight learns its rhythm and goes quiet.
        List<Map<String, Object>> weighIns = new java.util.ArrayList<>();
        for (int day = 17; day >= 10; day--) {
            weighIns.add(weight("q-" + day, "v1", now.minus(Duration.ofDays(day)), 80.0));
        }
        sync(user, batch("measurements", weighIns, "types", List.of(report("weight", "token-w"))));
        JsonNode weight = type(status(user), "weight");
        assertThat(weight.get("health").stringValue()).isEqualTo("STALE");
        assertThat(weight.get("ignored").booleanValue()).isFalse();
        assertThat(weight.get("quietAfterHours").intValue()).isEqualTo(72);
        assertThat(weight.get("sources")).singleElement().satisfies(source -> {
            assertThat(source.get("device").stringValue()).isEqualTo("Galaxy Watch7");
            assertThat(source.get("app").stringValue()).isEqualTo(SAMSUNG);
        });

        // Ignored: still stale, but no longer a warning. Types that aren't quiet are left alone.
        JsonNode ignoredStatus = api.body(
                api.post("/api/v1/sync/ignored", user.accessToken(), Map.of("types", List.of("weight", "steps"))));
        assertThat(type(ignoredStatus, "weight").get("ignored").booleanValue()).isTrue();
        assertThat(type(ignoredStatus, "weight").get("health").stringValue()).isEqualTo("STALE");
        assertThat(type(ignoredStatus, "steps").get("ignored").booleanValue()).isFalse();
        assertThat(tool.call(user.id()).types())
                .filteredOn(line -> line.type().equals("weight"))
                .singleElement()
                .satisfies(line -> assertThat(line.ignoredByUser()).isTrue());

        // Warn me again, then ignore again.
        JsonNode again = api.body(api.delete("/api/v1/sync/ignored/weight", user.accessToken(), null));
        assertThat(type(again, "weight").get("ignored").booleanValue()).isFalse();
        api.body(api.post("/api/v1/sync/ignored", user.accessToken(), Map.of("types", List.of("weight"))));

        // A new weigh-in, from another device: tracked as usual again.
        sync(user, batch("measurements", List.of(weight("q-new", "v1", now.minus(Duration.ofHours(2)), 79.5))));
        JsonNode back = type(status(user), "weight");
        assertThat(back.get("health").stringValue()).isEqualTo("OK");
        assertThat(back.get("ignored").booleanValue()).isFalse();

        assertThat(api.post("/api/v1/sync/ignored", user.accessToken(), Map.of("types", List.of("nope"))))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    // --- Disconnecting (FR-DEV-08) ---

    @Test
    void disconnectingKeepsTheDataUnlessAskedToDeleteIt() {
        TestUser user = consentedUser();
        Instant at = now.minus(Duration.ofHours(3));
        String typed = logMeasurementByHand(user, "weight", at, 101.4, null);
        sync(
                user,
                batch(
                        "measurements",
                                List.of(
                                        weight("w-1", "v1", at, 101.4),
                                        weight("w-2", "v1", at.minus(Duration.ofDays(1)), 101.9)),
                        "days", List.of(day(LocalDate.now(SYDNEY).minusDays(1), 8_000, 2_600.0)),
                        "sleep",
                                List.of(sleep(
                                        "s-1", "v1", now.minus(Duration.ofHours(10)), now.minus(Duration.ofHours(2)))),
                        "heartRateSamples",
                                List.of(Map.of(
                                        "at", now.minus(Duration.ofHours(1)).toString(), "bpm", 72)),
                        "types", List.of(report("weight", "token-w"))));

        JsonNode kept = api.body(api.delete(SYNC, user.accessToken(), null));
        assertThat(kept.get("dataDeleted").booleanValue()).isFalse();
        assertThat(type(status(user), "weight").get("changeToken").isNull()).isTrue();
        assertThat(count("sleep_session", user)).isEqualTo(1);

        MvcTestResult deleted = api.delete(SYNC + "?deleteData=true", user.accessToken(), null);
        assertThat(deleted).hasStatusOk();
        assertThat(api.body(deleted).get("dataDeleted").booleanValue()).isTrue();
        // Only the reading typed by hand is left.
        assertThat(entries(user)).extracting(e -> e.get("id").stringValue()).containsExactly(typed);
        assertThat(count("sleep_session", user)).isZero();
        assertThat(count("hr_sample_day", user)).isZero();
        assertThat(count("external_ref", user)).isZero();
        assertThat(ownerJdbc()
                        .queryForList("select action from app.audit_event where user_id = ?", String.class, user.id()))
                .contains("HEALTH_CONNECT_DISCONNECTED", "DEVICE_DATA_DELETED");
    }

    // --- Rules ---

    @Test
    void syncingNeedsHealthDataConsentAndSaneRecords() {
        TestUser user = api.registerUser();
        assertThat(api.post(SYNC, user.accessToken(), batch())).hasStatus(HttpStatus.FORBIDDEN);

        TestUser consented = consentedUser();
        assertThat(api.post(
                        SYNC,
                        consented.accessToken(),
                        batch("sleep", List.of(sleep("s-1", "v1", now, now.minusSeconds(60))))))
                .hasStatus(HttpStatus.BAD_REQUEST);
        Map<String, Object> bad = weight("w-1", "v1", now, 99);
        bad.put("recordType", "not a type");
        assertThat(api.post(SYNC, consented.accessToken(), batch("measurements", List.of(bad))))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void theExportHasTheDeviceData() {
        TestUser user = consentedUser();
        sync(
                user,
                batch(
                        "sleep",
                        List.of(sleep("s-1", "v1", now.minus(Duration.ofHours(10)), now.minus(Duration.ofHours(2))))));

        JsonNode export = api.body(api.post("/api/v1/me/export", user.accessToken(), null));

        JsonNode device = export.get("sections").get("deviceData");
        assertThat(device.get("sleep")).hasSize(1);
        assertThat(device.get("records").get(0).get("externalId").stringValue()).isEqualTo("s-1");
    }

    // --- Helpers ---

    private TestUser consentedUser() {
        return Consents.consentedUser(api);
    }

    /** A Health Connect BMR for the day before, so the device's total less the BMR share is the active burn. */
    private static Map<String, Object> bmr(Instant start) {
        return batch(
                "measurements",
                List.of(measurement("basalMetabolicRate", "b-1", "v1", start.minus(Duration.ofDays(1)), 2400)));
    }

    private String startWorkout(TestUser user, Instant start) {
        MvcTestResult started = api.post(
                "/api/v1/workouts",
                user.accessToken(),
                Map.of("id", UUID.randomUUID().toString(), "name", "Gym", "startedAt", start.toString()));
        assertThat(started).hasStatus(HttpStatus.CREATED);
        return api.body(started).get("id").stringValue();
    }

    private void finishWorkout(TestUser user, String workout, Instant end) {
        assertThat(api.post(
                        "/api/v1/workouts/" + workout + "/finish",
                        user.accessToken(),
                        Map.of("endedAt", end.toString())))
                .hasStatusOk();
    }

    /** A workout logged in the app, from start to end. */
    private String workout(TestUser user, Instant start, Instant end) {
        String id = startWorkout(user, start);
        finishWorkout(user, id, end);
        return id;
    }

    private JsonNode workoutSummary(TestUser user, String workout) {
        return api.body(api.get("/api/v1/workouts/" + workout, user.accessToken()))
                .get("summary");
    }

    /** The finished workout's own activity entry. */
    private JsonNode gymEntry(TestUser user) {
        return entries(user).stream()
                .filter(SyncIntegrationTest::isWorkout)
                .findFirst()
                .orElseThrow();
    }

    private static boolean isWorkout(JsonNode entry) {
        return "WORKOUT".equals(entry.get("source").stringValue());
    }

    /** Every entry that isn't deleted, from the last 300 days to tomorrow. */
    private List<JsonNode> entries(TestUser user) {
        LocalDate today = LocalDate.now(SYDNEY);
        MvcTestResult result = api.get(
                "/api/v1/entries?from=" + today.minusDays(300) + "&to=" + today.plusDays(1), user.accessToken());
        assertThat(result).hasStatusOk();
        return api.body(result).get("entries").valueStream().toList();
    }

    private JsonNode effective(TestUser user, LocalDate date) {
        MvcTestResult result = api.get("/api/v1/effective?from=" + date + "&to=" + date, user.accessToken());
        assertThat(result).hasStatusOk();
        return api.body(result).get(0);
    }

    private static String activityType(JsonNode entry) {
        JsonNode activity = entry.get("activity");
        return activity == null || activity.isNull()
                ? null
                : activity.get("type").stringValue();
    }

    private static String kindOf(JsonNode entry) {
        return entry.get("kind").stringValue().toLowerCase(java.util.Locale.ROOT);
    }

    private JsonNode logByHand(TestUser user, Map<String, Object> entry) {
        MvcTestResult result = api.post("/api/v1/entries", user.accessToken(), Map.of("entries", List.of(entry)));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result).get("entries").get(0);
    }

    private String logMeasurementByHand(TestUser user, String type, Instant at, double value, Double value2) {
        var local = at.atZone(SYDNEY);
        Map<String, Object> measurement = batch("typeKey", type, "value", value);
        if (value2 != null) {
            measurement.put("value2", value2);
        }
        return logByHand(
                        user,
                        Map.of(
                                "kind",
                                "MEASUREMENT",
                                "occurredOn",
                                local.toLocalDate().toString(),
                                "time",
                                local.toLocalTime().toString(),
                                "measurement",
                                measurement))
                .get("id")
                .stringValue();
    }

    private JsonNode sync(TestUser user, Map<String, Object> batch) {
        MvcTestResult result = api.post(SYNC, user.accessToken(), batch);
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private JsonNode status(TestUser user) {
        MvcTestResult result = api.get(STATUS, user.accessToken());
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private static JsonNode type(JsonNode status, String key) {
        for (JsonNode type : status.get("types")) {
            if (type.get("key").stringValue().equals(key)) {
                return type;
            }
        }
        throw new AssertionError("No type " + key);
    }

    private JsonNode deviceDay(TestUser user) {
        return entries(user).stream()
                .filter(e -> e.get("activity") != null && !e.get("activity").isNull())
                .filter(e -> e.get("activity").get("type").stringValue().equals("device_day"))
                .findFirst()
                .orElseThrow();
    }

    private static int count(String table, TestUser user) {
        return ownerJdbc()
                .queryForObject("select count(*) from app." + table + " where user_id = ?", Integer.class, user.id());
    }

    /** A minute after midnight today, Sydney time: always today, and never in the future. */
    private static Instant earlyToday() {
        return LocalDate.now(SYDNEY).atStartOfDay(SYDNEY).toInstant().plus(Duration.ofMinutes(1));
    }

    private static Map<String, Object> batch(Object... keysAndValues) {
        Map<String, Object> batch = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            batch.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return batch;
    }

    private static Map<String, Object> weight(String id, String version, Instant at, double kg) {
        return measurement("weight", id, version, at, kg);
    }

    private static Map<String, Object> measurement(String type, String id, String version, Instant at, double value) {
        return batch(
                "recordType",
                type,
                "externalId",
                id,
                "version",
                version,
                "at",
                at.toString(),
                "value",
                value,
                "dataOrigin",
                SAMSUNG,
                "device",
                "Galaxy Watch7");
    }

    private static Map<String, Object> sleep(String id, String version, Instant start, Instant end) {
        Instant mid = start.plus(Duration.between(start, end).dividedBy(2));
        return batch(
                "externalId",
                id,
                "version",
                version,
                "startAt",
                start.toString(),
                "endAt",
                end.toString(),
                "stages",
                List.of(
                        Map.of("stage", "deep", "startAt", mid.toString(), "endAt", end.toString()),
                        Map.of("stage", "light", "startAt", start.toString(), "endAt", mid.toString())),
                "dataOrigin",
                SAMSUNG);
    }

    private static Map<String, Object> exercise(String id, String version, Instant start, Instant end) {
        return batch(
                "externalId",
                id,
                "version",
                version,
                "startAt",
                start.toString(),
                "endAt",
                end.toString(),
                "exerciseType",
                "STRENGTH_TRAINING",
                "totalKcal",
                400.0,
                "minHeartRate",
                70,
                "avgHeartRate",
                128.0,
                "maxHeartRate",
                161,
                "dataOrigin",
                SAMSUNG,
                "device",
                "Galaxy Watch7");
    }

    /** A finished day's totals. */
    private static Map<String, Object> day(LocalDate date, int steps, Double totalKcal) {
        return dayAsOf(date, steps, totalKcal);
    }

    private static Map<String, Object> dayAsOf(LocalDate date, int steps, Double totalKcal) {
        Instant end = date.plusDays(1).atStartOfDay(SYDNEY).toInstant();
        Instant asOf = end.isAfter(Instant.now()) ? Instant.now() : end;
        Map<String, Object> day = batch(
                "date",
                date.toString(),
                "asOf",
                asOf.toString(),
                "steps",
                steps,
                "stepsByHour",
                Collections.nCopies(24, steps / 24),
                "dataOrigins",
                List.of(SAMSUNG, "com.google.android.apps.healthdata"));
        if (totalKcal != null) {
            day.put("totalKcal", totalKcal);
        }
        return day;
    }

    private static Map<String, Object> report(String type, String token) {
        return Map.of("recordType", type, "changeToken", token);
    }
}
