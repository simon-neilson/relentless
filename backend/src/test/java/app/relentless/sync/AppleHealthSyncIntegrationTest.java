package app.relentless.sync;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/**
 * Apple Health as a second hub beside Health Connect (FR-DEV-11, FR-DEV-12): its own ids, sources and
 * sync state; a day both phones sent takes the larger of each figure; and disconnecting one hub
 * leaves the other's data and place as they were. All figures are made up.
 */
class AppleHealthSyncIntegrationTest extends IntegrationTest {

    private static final String HEALTH_CONNECT = "/api/v1/sync/health-connect";
    private static final String APPLE_HEALTH = "/api/v1/sync/healthkit";
    private static final ZoneId SYDNEY = ZoneId.of("Australia/Sydney");
    private static final String ANDROID_APP = "com.example.android.fitness";
    private static final String IPHONE_APP = "com.example.ios.fitness";

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    @Test
    void appleHealthRecordsComeInUnderTheirOwnHub() {
        TestUser user = consentedUser();
        sync(
                user,
                APPLE_HEALTH,
                batch(
                        "measurements",
                                List.of(measurement("weight", "A1B2-weight", now.minus(Duration.ofHours(2)), 80.5)),
                        "sleep",
                                List.of(sleep(
                                        "A1B2-sleep", now.minus(Duration.ofHours(10)), now.minus(Duration.ofHours(2)))),
                        "types", List.of(report("weight", "anchor-w"))));

        assertThat(entries(user))
                .singleElement()
                .satisfies(
                        entry -> assertThat(entry.get("source").stringValue()).isEqualTo("APPLE_HEALTH"));
        assertThat(column("select distinct source from app.external_ref where user_id = ?", user))
                .containsExactly("apple_health");
        assertThat(column("select source from app.sleep_session where user_id = ?", user))
                .containsExactly("apple_health");

        // Each hub has its own place: Apple Health's token isn't Health Connect's.
        JsonNode apple = status(user, "APPLE_HEALTH");
        assertThat(apple.get("hub").stringValue()).isEqualTo("APPLE_HEALTH");
        assertThat(type(apple, "weight").get("record").stringValue()).isEqualTo("HKQuantityTypeIdentifierBodyMass");
        assertThat(type(apple, "weight").get("changeToken").stringValue()).isEqualTo("anchor-w");
        assertThat(type(status(user, "HEALTH_CONNECT"), "weight")
                        .get("changeToken")
                        .isNull())
                .isTrue();
        // Without a hub, the one synced most recently.
        assertThat(status(user, null).get("hub").stringValue()).isEqualTo("APPLE_HEALTH");
    }

    @Test
    void theSameIdInEachHubIsTwoRecords() {
        TestUser user = consentedUser();
        Instant at = now.minus(Duration.ofHours(2));
        sync(user, HEALTH_CONNECT, batch("measurements", List.of(measurement("weight", "same-id", at, 80.5))));

        JsonNode second =
                sync(user, APPLE_HEALTH, batch("measurements", List.of(measurement("weight", "same-id", at, 80.5))));

        assertThat(second.get("created").intValue()).isEqualTo(1);
        assertThat(count("external_ref", user)).isEqualTo(2);
    }

    @Test
    void aDayBothPhonesSentTakesTheLargerOfEachFigure() {
        TestUser user = consentedUser();
        LocalDate yesterday = LocalDate.now(SYDNEY).minusDays(1);
        sync(user, HEALTH_CONNECT, batch("days", List.of(day(yesterday, 9_000, 2_500.0, ANDROID_APP))));
        String id = deviceDay(user).get("id").stringValue();

        sync(user, APPLE_HEALTH, batch("days", List.of(day(yesterday, 7_200, 2_900.0, IPHONE_APP))));

        // One entry, never two and never a sum: the larger steps, and the larger total calories.
        JsonNode entry = deviceDay(user);
        assertThat(entry.get("id").stringValue()).isEqualTo(id);
        assertThat(entry.get("activity").get("steps").intValue()).isEqualTo(9_000);
        assertThat(entry.get("assumptions").valueStream().map(JsonNode::stringValue))
                .contains("Total calories 2,900 kcal");
        assertThat(count("device_day_hub", user)).isEqualTo(2);

        // The iPhone walks further: its steps win now, with its hours.
        sync(user, APPLE_HEALTH, batch("days", List.of(day(yesterday, 12_000, 2_900.0, IPHONE_APP))));
        assertThat(deviceDay(user).get("activity").get("steps").intValue()).isEqualTo(12_000);
        assertThat(hours(user, yesterday).get(10).intValue()).isEqualTo(500);
        assertThat(entries(user)).hasSize(1);
    }

    @Test
    void aDaySyncedBeforeThereWereTwoHubsStillCompetes() {
        TestUser user = consentedUser();
        LocalDate yesterday = LocalDate.now(SYDNEY).minusDays(1);
        sync(user, HEALTH_CONNECT, batch("days", List.of(day(yesterday, 9_000, 2_500.0, ANDROID_APP))));
        // As a day synced before each hub's figures were kept.
        ownerJdbc().update("delete from app.device_day_hub where user_id = ?", user.id());

        sync(user, APPLE_HEALTH, batch("days", List.of(day(yesterday, 7_200, 2_100.0, IPHONE_APP))));

        JsonNode entry = deviceDay(user);
        assertThat(entry.get("activity").get("steps").intValue()).isEqualTo(9_000);
        assertThat(entry.get("assumptions").valueStream().map(JsonNode::stringValue))
                .contains("Total calories 2,500 kcal");
        assertThat(hours(user, yesterday).get(10).intValue()).isEqualTo(375);
    }

    @Test
    void disconnectingOneHubLeavesTheOther() {
        TestUser user = consentedUser();
        LocalDate yesterday = LocalDate.now(SYDNEY).minusDays(1);
        LocalDate twoDaysAgo = yesterday.minusDays(1);
        sync(
                user,
                HEALTH_CONNECT,
                batch(
                        "days", List.of(day(yesterday, 9_000, 2_500.0, ANDROID_APP)),
                        "sleep",
                                List.of(sleep(
                                        "hc-sleep", now.minus(Duration.ofHours(34)), now.minus(Duration.ofHours(26)))),
                        "types", List.of(report("steps", "token-hc"))));
        sync(
                user,
                APPLE_HEALTH,
                batch(
                        "days",
                                List.of(
                                        day(yesterday, 12_000, 2_900.0, IPHONE_APP),
                                        day(twoDaysAgo, 6_000, 2_300.0, IPHONE_APP)),
                        "sleep",
                                List.of(sleep(
                                        "ah-sleep", now.minus(Duration.ofHours(10)), now.minus(Duration.ofHours(2)))),
                        "types", List.of(report("steps", "anchor-ah"))));
        String shared = deviceDay(user).get("id").stringValue();
        assertThat(entries(user)).hasSize(2);

        MvcTestResult deleted = api.delete(APPLE_HEALTH + "?deleteData=true", user.accessToken(), null);

        assertThat(deleted).hasStatusOk();
        // The day both sent keeps its entry, now with Health Connect's figures; the iPhone's own day goes.
        assertThat(entries(user)).singleElement().satisfies(entry -> {
            assertThat(entry.get("id").stringValue()).isEqualTo(shared);
            assertThat(entry.get("activity").get("steps").intValue()).isEqualTo(9_000);
        });
        assertThat(hours(user, yesterday).get(10).intValue()).isEqualTo(375);
        assertThat(column("select source from app.sleep_session where user_id = ?", user))
                .containsExactly("health_connect");
        assertThat(column("select distinct source from app.external_ref where user_id = ?", user))
                .containsExactly("health_connect");
        assertThat(column("select hub from app.device_day_hub where user_id = ?", user))
                .containsExactly("health_connect");
        // Health Connect's place is untouched; Apple Health's is forgotten.
        assertThat(type(status(user, "HEALTH_CONNECT"), "steps")
                        .get("changeToken")
                        .stringValue())
                .isEqualTo("token-hc");
        assertThat(type(status(user, "APPLE_HEALTH"), "steps")
                        .get("changeToken")
                        .isNull())
                .isTrue();
        assertThat(column("select action from app.audit_event where user_id = ?", user))
                .contains("DEVICE_DATA_DELETED");
    }

    @Test
    void disconnectingAppleHealthWithoutDeletingIsAudited() {
        TestUser user = consentedUser();
        sync(user, APPLE_HEALTH, batch("types", List.of(report("steps", "anchor-ah"))));

        JsonNode kept = api.body(api.delete(APPLE_HEALTH, user.accessToken(), null));

        assertThat(kept.get("dataDeleted").booleanValue()).isFalse();
        assertThat(column("select action from app.audit_event where user_id = ?", user))
                .contains("APPLE_HEALTH_DISCONNECTED");
    }

    // --- Helpers ---

    private TestUser consentedUser() {
        return Consents.consentedUser(api);
    }

    private JsonNode sync(TestUser user, String path, Map<String, Object> batch) {
        MvcTestResult result = api.post(path, user.accessToken(), batch);
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private JsonNode status(TestUser user, String hub) {
        MvcTestResult result = api.get("/api/v1/sync/status" + (hub == null ? "" : "?hub=" + hub), user.accessToken());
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

    private List<JsonNode> entries(TestUser user) {
        LocalDate today = LocalDate.now(SYDNEY);
        MvcTestResult result =
                api.get("/api/v1/entries?from=" + today.minusDays(30) + "&to=" + today.plusDays(1), user.accessToken());
        assertThat(result).hasStatusOk();
        return api.body(result).get("entries").valueStream().toList();
    }

    private JsonNode deviceDay(TestUser user) {
        LocalDate yesterday = LocalDate.now(SYDNEY).minusDays(1);
        return entries(user).stream()
                .filter(e -> e.get("activity") != null && !e.get("activity").isNull())
                .filter(e -> e.get("activity").get("type").stringValue().equals("device_day"))
                .filter(e -> e.get("occurredOn").stringValue().equals(yesterday.toString()))
                .findFirst()
                .orElseThrow();
    }

    private JsonNode hours(TestUser user, LocalDate date) {
        return api.body(api.get("/api/v1/sync/daily?from=" + date + "&to=" + date, user.accessToken()))
                .get("days")
                .get(0)
                .get("stepsByHour");
    }

    private static List<String> column(String sql, TestUser user) {
        return ownerJdbc().queryForList(sql, String.class, user.id());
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

    private static Map<String, Object> measurement(String type, String id, Instant at, double value) {
        return batch(
                "recordType", type,
                "externalId", id,
                "version", at.toString(),
                "at", at.toString(),
                "value", value,
                "dataOrigin", IPHONE_APP,
                "device", "Watch");
    }

    private static Map<String, Object> sleep(String id, Instant start, Instant end) {
        return batch(
                "externalId",
                id,
                "version",
                "v1",
                "startAt",
                start.toString(),
                "endAt",
                end.toString(),
                "stages",
                List.of(Map.of("stage", "light", "startAt", start.toString(), "endAt", end.toString())),
                "dataOrigin",
                IPHONE_APP);
    }

    /** A finished day's totals from one app. */
    private static Map<String, Object> day(LocalDate date, int steps, double totalKcal, String app) {
        Instant end = date.plusDays(1).atStartOfDay(SYDNEY).toInstant();
        Instant asOf = end.isAfter(Instant.now()) ? Instant.now() : end;
        return batch(
                "date", date.toString(),
                "asOf", asOf.toString(),
                "steps", steps,
                "stepsByHour", Collections.nCopies(24, steps / 24),
                "totalKcal", totalKcal,
                "dataOrigins", List.of(app));
    }

    private static Map<String, Object> report(String type, String token) {
        return Map.of("recordType", type, "changeToken", token);
    }
}
