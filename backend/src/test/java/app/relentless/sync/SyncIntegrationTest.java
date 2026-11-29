package app.relentless.sync;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import app.relentless.sync.FakeDeviceEntries.Entry;
import app.relentless.sync.seams.ActiveKcalMethod;
import app.relentless.sync.seams.DeviceOverride;
import app.relentless.sync.seams.EntryKind;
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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/**
 * Health Connect sync end to end (FR-DEV-02 to FR-DEV-09): dedupe through external_ref, the overlap
 * rules, sync status, disconnecting. Entries, workouts and overrides are the in-memory stand-ins
 * until M4 and M7 land.
 */
class SyncIntegrationTest extends IntegrationTest {

    private static final String SYNC = "/api/v1/sync/health-connect";
    private static final String STATUS = "/api/v1/sync/status";
    private static final ZoneId SYDNEY = ZoneId.of("Australia/Sydney");
    private static final String SAMSUNG = "com.sec.android.app.shealth";

    @Autowired
    private FakeDeviceEntries entries;

    @Autowired
    private FakeWorkouts workouts;

    @Autowired
    private FakeOverrides overrides;

    @Autowired
    private DeviceDayService days;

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
        assertThat(entries.of(user.id())).hasSize(2);
        assertThat(count("sleep_session", user)).isEqualTo(1);
        assertThat(count("external_ref", user)).isEqualTo(3);
    }

    @Test
    void aChangedRecordUpdatesWhatItBecameInPlace() {
        TestUser user = consentedUser();
        Instant at = now.minus(Duration.ofHours(2));
        sync(user, batch("measurements", List.of(weight("w-1", "v1", at, 101.4))));
        UUID id = entries.of(user.id()).getFirst().id();

        JsonNode result = sync(user, batch("measurements", List.of(weight("w-1", "v2", at, 100.9))));

        assertThat(result.get("updated").intValue()).isEqualTo(1);
        // Same id, so an override pointing at the reading survives the re-sync (FR-HIST-04).
        assertThat(entries.of(user.id())).singleElement().satisfies(entry -> {
            assertThat(entry.id()).isEqualTo(id);
            assertThat(entry.value()).isEqualTo(100.9);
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
        assertThat(entries.of(user.id())).isEmpty();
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
                        "select occurred_on, stages::text as stages, data_origin from app.sleep_session where user_id = ?",
                        user.id());
        assertThat(row.get("occurred_on").toString()).isEqualTo("2026-11-28");
        assertThat(row.get("stages").toString()).contains("\"stage\": \"deep\"");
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
        Entry entry = deviceDay(user);
        assertThat(entry.day().steps()).isEqualTo(9_000);
        assertThat(entry.day().stepsByHour()).hasSize(24);
        assertThat(entry.day().totalKcal()).isEqualTo(2_900.0);
        assertThat(entry.day().activeKcal()).isEqualTo(800.0);
        assertThat(entry.day().activeKcalMethod()).isEqualTo(ActiveKcalMethod.TOTAL_MINUS_BMR_RECORD);
        assertThat(entry.day().provenance().dataOrigin()).isEqualTo(SAMSUNG + ",com.google.android.apps.healthdata");

        // The same totals again: nothing to do.
        assertThat(sync(user, batch("days", List.of(day))).get("unchanged").intValue())
                .isEqualTo(1);

        // A new BMR record works the day out again, in place.
        sync(user, batch("measurements", List.of(measurement("basalMetabolicRate", "b-2", "v1", morning, 2000))));
        JsonNode again = sync(user, batch("days", List.of(day)));
        assertThat(again.get("updated").intValue()).isEqualTo(1);
        assertThat(deviceDay(user).id()).isEqualTo(entry.id());
        assertThat(deviceDay(user).day().activeKcal()).isEqualTo(900.0);
    }

    @Test
    void deviceStepsReplaceChatStepsUnlessOverridden() {
        TestUser user = consentedUser();
        LocalDate yesterday = LocalDate.now(SYDNEY).minusDays(1);
        entries.logActivityByHand(user.id(), yesterday, 3_000, 250.0);
        sync(user, batch("days", List.of(day(yesterday, 6_000, null))));

        DeviceDayService.EffectiveDay plain = days.effective(user.id(), yesterday);
        assertThat(plain.steps()).isEqualTo(new OverlapRules.Effective(6_000.0, OverlapRules.Basis.DEVICE));
        // No device active calories without a total, so deviceWhenAvailable uses what was logged.
        assertThat(plain.activeKcal()).isEqualTo(new OverlapRules.Effective(250.0, OverlapRules.Basis.LOGGED));

        overrides.set(user.id(), yesterday, "steps", new DeviceOverride(DeviceOverride.Mode.ADD, 4_000.0, null));
        assertThat(days.effective(user.id(), yesterday).steps().value()).isEqualTo(10_000.0);

        // The override survives a re-sync with a new total, and removing it brings the device value back.
        sync(user, batch("days", List.of(day(yesterday, 6_500, null))));
        assertThat(days.effective(user.id(), yesterday).steps().value()).isEqualTo(10_500.0);
        overrides.remove(user.id(), yesterday, "steps");
        assertThat(days.effective(user.id(), yesterday).steps().value()).isEqualTo(6_500.0);
    }

    // --- Measurement merge (FR-DEV-06) ---

    @Test
    void aReadingLoggedByHandMergesWithTheMatchingDeviceReading() {
        TestUser user = consentedUser();
        Instant at = now.minus(Duration.ofHours(3));
        UUID typed = entries.logMeasurementByHand(user.id(), "weight", at, 101.4, null);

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
        assertThat(entries.of(user.id())).hasSize(2);
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select entity_id from app.external_ref where user_id = ? and external_id = 'w-1'",
                                UUID.class,
                                user.id()))
                .isEqualTo(typed);

        // Deleting the device reading leaves the one typed by hand.
        sync(user, batch("deletions", List.of(Map.of("externalId", "w-1"))));
        assertThat(entries.get(typed)).isPresent();
    }

    @Test
    void bloodPressureMergesOnlyWhenBothNumbersMatch() {
        TestUser user = consentedUser();
        Instant at = now.minus(Duration.ofHours(1));
        entries.logMeasurementByHand(user.id(), "blood_pressure", at, 128, 82.0);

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
        UUID workout = workouts.log(user.id(), start, start.plus(Duration.ofMinutes(60)));
        sync(
                user,
                batch(
                        "measurements",
                        List.of(measurement(
                                "basalMetabolicRate", "b-1", "v1", start.minus(Duration.ofDays(1)), 2400))));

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
        // 400 total over an hour, less an hour's basal (100 of 2,400 a day).
        assertThat(workouts.attachedTo(workout).activeKcal()).isEqualTo(300.0);
        assertThat(workouts.attachedTo(workout).avgHeartRate()).isEqualTo(128.0);
        assertThat(entries.of(user.id()).stream().filter(e -> e.exercise() != null))
                .singleElement()
                .satisfies(e -> assertThat(e.exercise().externalId()).isEqualTo("e-walk"));

        sync(user, batch("deletions", List.of(Map.of("externalId", "e-gym"))));
        assertThat(workouts.attachedTo(workout)).isNull();
    }

    // --- The registry's switches (FR-DEV-02) ---

    @Test
    void typesSwitchedOffAreSkippedAndNutritionIsNeverImported() {
        TestUser user = consentedUser();
        assertThat(api.patch("/api/v1/sync/types/weight", user.accessToken(), Map.of("enabled", false)))
                .hasStatusOk();

        JsonNode result =
                sync(user, batch("measurements", List.of(weight("w-1", "v1", now.minus(Duration.ofHours(1)), 99.0))));

        assertThat(result.get("skipped").intValue()).isEqualTo(1);
        assertThat(entries.of(user.id())).isEmpty();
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

    @Test
    void withoutEntriesTypesThatBecomeEntriesWaitForALaterSync() {
        TestUser user = consentedUser();
        entries.setAvailable(false);
        try {
            JsonNode result = sync(
                    user,
                    batch(
                            "measurements", List.of(weight("w-1", "v1", now.minus(Duration.ofHours(1)), 99.0)),
                            "sleep",
                                    List.of(sleep(
                                            "s-1",
                                            "v1",
                                            now.minus(Duration.ofHours(10)),
                                            now.minus(Duration.ofHours(2)))),
                            "types", List.of(report("weight", "token-w"), report("sleep", "token-s"))));

            assertThat(result.get("deferredTypes").valueStream().map(JsonNode::stringValue))
                    .containsExactly("weight");
            JsonNode status = status(user);
            assertThat(type(status, "weight").get("lastError").stringValue()).isEqualTo("entries_unavailable");
            assertThat(type(status, "weight").get("changeToken").isNull()).isTrue();
            assertThat(type(status, "weight").get("health").stringValue()).isEqualTo("ERROR");
            assertThat(type(status, "sleep").get("changeToken").stringValue()).isEqualTo("token-s");
            assertThat(count("sleep_session", user)).isEqualTo(1);
        } finally {
            entries.setAvailable(true);
        }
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
                        "measurements",
                                List.of(measurement(
                                        "restingHeartRate", "r-1", "v1", now.minus(Duration.ofMinutes(30)), 54))));

        assertThat(count("hr_sample", user)).isEqualTo(1);
        Map<String, Object> day = ownerJdbc().queryForMap("select * from app.hr_daily where user_id = ?", user.id());
        assertThat(day.get("avg_bpm").toString()).isEqualTo("71.3");
        assertThat(day.get("resting_bpm").toString()).isEqualTo("54");

        // Keeping none sweeps out what was kept.
        api.patch("/api/v1/settings", user.accessToken(), Map.of("sync.hrRawRetentionDays", 0));
        sync(user, batch("heartRateSamples", List.of(Map.of("at", now.toString(), "bpm", 80))));
        assertThat(count("hr_sample", user)).isZero();
    }

    // --- Sync status (FR-DEV-07, FR-DEV-09) ---

    @Test
    void statusTellsMissingDataFromTypesNobodyShares() {
        TestUser user = consentedUser();

        JsonNode fresh = status(user);
        assertThat(fresh.get("lastSyncedAt").isNull()).isTrue();
        assertThat(fresh.get("historyDays").intValue()).isEqualTo(365);
        assertThat(fresh.get("backgroundIntervalMinutes").intValue()).isEqualTo(60);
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

    // --- Disconnecting (FR-DEV-08) ---

    @Test
    void disconnectingKeepsTheDataUnlessAskedToDeleteIt() {
        TestUser user = consentedUser();
        Instant at = now.minus(Duration.ofHours(3));
        UUID typed = entries.logMeasurementByHand(user.id(), "weight", at, 101.4, null);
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
        assertThat(entries.of(user.id())).extracting(Entry::id).containsExactly(typed);
        assertThat(count("sleep_session", user)).isZero();
        assertThat(count("hr_sample", user)).isZero();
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
        assertThat(device.get("records").get(0).get("healthConnectId").stringValue())
                .isEqualTo("s-1");
    }

    // --- Helpers ---

    private TestUser consentedUser() {
        TestUser user = api.registerUser();
        List<Map<String, Object>> decisions = List.of("TERMS", "PRIVACY", "HEALTH_DATA", "AI_PROCESSING").stream()
                .map(kind -> Map.<String, Object>of("kind", kind, "action", "GRANT", "version", 1))
                .toList();
        assertThat(api.post("/api/v1/me/consents", user.accessToken(), Map.of("decisions", decisions)))
                .hasStatusOk();
        return user;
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

    private Entry deviceDay(TestUser user) {
        return entries.of(user.id()).stream()
                .filter(e -> e.kind() == EntryKind.ACTIVITY && e.day() != null)
                .findFirst()
                .orElseThrow();
    }

    private static int count(String table, TestUser user) {
        return ownerJdbc()
                .queryForObject("select count(*) from app." + table + " where user_id = ?", Integer.class, user.id());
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
