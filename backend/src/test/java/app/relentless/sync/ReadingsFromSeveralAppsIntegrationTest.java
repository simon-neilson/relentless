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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/**
 * Readings of one type from different apps within half an hour: the latest counts, settled on the
 * server across syncs and hubs (FR-DEV-06, D74). All figures and apps are made up.
 */
class ReadingsFromSeveralAppsIntegrationTest extends IntegrationTest {

    private static final String HEALTH_CONNECT = "/api/v1/sync/health-connect";
    private static final String APPLE_HEALTH = "/api/v1/sync/healthkit";
    private static final ZoneId SYDNEY = ZoneId.of("Australia/Sydney");
    private static final String SCALE_APP = "com.example.scale";
    private static final String FITNESS_APP = "com.example.fitness";

    private final Instant at = Instant.now().truncatedTo(ChronoUnit.SECONDS).minus(Duration.ofHours(3));

    @Test
    void aLaterReadingFromAnotherAppWinsEvenInALaterSync() {
        TestUser user = consentedUser();
        syncReadings(user, HEALTH_CONNECT, weight("w-scale", "v1", at, 81.4, SCALE_APP));

        JsonNode result = syncReadings(
                user, HEALTH_CONNECT, weight("w-fit", "v1", at.plus(Duration.ofMinutes(10)), 80.6, FITNESS_APP));

        // Smaller, but later: it counts, and the scale's earlier reading no longer does.
        assertThat(result.get("created").intValue()).isEqualTo(1);
        assertThat(weights(user)).containsExactly("80.6");
        assertThat(link(user, "w-scale")).isEqualTo("outranked");
        assertThat(link(user, "w-fit")).isEqualTo("own");
        assertThat(entityOf(user, "w-scale")).isEqualTo(entityOf(user, "w-fit"));
    }

    @Test
    void anEarlierReadingArrivingLaterLosesAndSaysSo() {
        TestUser user = consentedUser();
        syncReadings(user, HEALTH_CONNECT, weight("w-fit", "v1", at.plus(Duration.ofMinutes(10)), 80.6, FITNESS_APP));

        JsonNode result = syncReadings(user, HEALTH_CONNECT, weight("w-scale", "v1", at, 81.4, SCALE_APP));

        assertThat(result.get("created").intValue()).isZero();
        assertThat(result.get("merged").intValue()).isEqualTo(1);
        assertThat(weights(user)).containsExactly("80.6");
    }

    @Test
    void readingsHalfAnHourApartOrFromOneAppAllCount() {
        TestUser user = consentedUser();

        syncReadings(
                user,
                HEALTH_CONNECT,
                weight("w-1", "v1", at, 81.4, SCALE_APP),
                weight("w-2", "v1", at.plus(Duration.ofMinutes(5)), 81.2, SCALE_APP),
                weight("w-3", "v1", at.plus(Duration.ofMinutes(36)), 80.9, FITNESS_APP));

        assertThat(weights(user)).containsExactlyInAnyOrder("81.4", "81.2", "80.9");
    }

    @Test
    void whenTheWinnerIsDeletedTheReadingItBeatCountsAgain() {
        TestUser user = consentedUser();
        syncReadings(user, HEALTH_CONNECT, weight("w-scale", "v1", at, 81.4, SCALE_APP));
        syncReadings(user, HEALTH_CONNECT, weight("w-fit", "v1", at.plus(Duration.ofMinutes(10)), 80.6, FITNESS_APP));

        JsonNode result = sync(user, HEALTH_CONNECT, batch("deletions", List.of(Map.of("externalId", "w-fit"))));

        assertThat(result.get("deleted").intValue()).isEqualTo(1);
        assertThat(weights(user)).containsExactly("81.4");
        assertThat(link(user, "w-scale")).isEqualTo("own");
    }

    @Test
    void aReadingThatMovesAwayLetsTheOneItBeatCountAgain() {
        TestUser user = consentedUser();
        syncReadings(
                user,
                HEALTH_CONNECT,
                weight("w-scale", "v1", at, 81.4, SCALE_APP),
                weight("w-fit", "v1", at.plus(Duration.ofMinutes(10)), 80.6, FITNESS_APP));
        assertThat(weights(user)).containsExactly("80.6");

        syncReadings(user, HEALTH_CONNECT, weight("w-fit", "v2", at.plus(Duration.ofMinutes(50)), 80.6, FITNESS_APP));

        assertThat(weights(user)).containsExactlyInAnyOrder("81.4", "80.6");
    }

    @Test
    void aReadingTheUserDeletedStaysDeleted() {
        TestUser user = consentedUser();
        syncReadings(user, HEALTH_CONNECT, weight("w-scale", "v1", at, 81.4, SCALE_APP));
        String id = entries(user).getFirst().get("id").stringValue();
        assertThat(api.delete("/api/v1/entries/" + id, user.accessToken(), null))
                .hasStatus2xxSuccessful();

        syncReadings(user, HEALTH_CONNECT, weight("w-fit", "v1", at.plus(Duration.ofMinutes(10)), 80.6, FITNESS_APP));
        sync(user, HEALTH_CONNECT, batch("deletions", List.of(Map.of("externalId", "w-fit"))));

        // Their choice stands: it never comes back, not even when the reading after it goes.
        assertThat(entries(user)).isEmpty();
    }

    @Test
    void readingsFromEachHubAreWeighedTogetherAndDisconnectingOneBringsTheOtherBack() {
        TestUser user = consentedUser();
        syncReadings(user, APPLE_HEALTH, weight("A1-weight", "v1", at, 81.4, SCALE_APP + ".ios"));
        syncReadings(
                user, HEALTH_CONNECT, weight("hc-weight", "v1", at.plus(Duration.ofMinutes(10)), 80.6, FITNESS_APP));
        assertThat(weights(user)).containsExactly("80.6");

        assertThat(api.delete(HEALTH_CONNECT + "?deleteData=true", user.accessToken(), null))
                .hasStatusOk();

        assertThat(entries(user)).singleElement().satisfies(entry -> {
            assertThat(entry.get("measurement").get("value").decimalValue()).isEqualByComparingTo("81.4");
            assertThat(entry.get("source").stringValue()).isEqualTo("APPLE_HEALTH");
        });
    }

    @Test
    void aBloodPressureAtTheSameMomentTakesTheLarger() {
        TestUser user = consentedUser();
        Map<String, Object> cuff = measurement("bloodPressure", "bp-cuff", "v1", at, 128, SCALE_APP);
        cuff.put("value2", 82.0);
        Map<String, Object> watch = measurement("bloodPressure", "bp-watch", "v1", at, 124, FITNESS_APP);
        watch.put("value2", 85.0);

        syncReadings(user, HEALTH_CONNECT, cuff, watch);

        assertThat(entries(user)).singleElement().satisfies(entry -> {
            assertThat(entry.get("measurement").get("value").decimalValue()).isEqualByComparingTo("128");
            assertThat(entry.get("measurement").get("value2").decimalValue()).isEqualByComparingTo("82");
        });
    }

    @Test
    void theExportHasTheReadingThatLost() {
        TestUser user = consentedUser();
        syncReadings(
                user,
                HEALTH_CONNECT,
                weight("w-scale", "v1", at, 81.4, SCALE_APP),
                weight("w-fit", "v1", at.plus(Duration.ofMinutes(10)), 80.6, FITNESS_APP));

        JsonNode export = api.body(api.post("/api/v1/me/export", user.accessToken(), null));

        JsonNode records = export.get("sections").get("deviceData").get("records");
        assertThat(records.valueStream()
                        .filter(r -> r.get("externalId").stringValue().equals("w-scale"))
                        .map(r -> r.get("value").decimalValue().toPlainString()))
                .containsExactly("81.4");
    }

    // --- Helpers ---

    private TestUser consentedUser() {
        return Consents.consentedUser(api);
    }

    @SafeVarargs
    private JsonNode syncReadings(TestUser user, String hub, Map<String, Object>... readings) {
        return sync(user, hub, batch("measurements", List.of(readings)));
    }

    private JsonNode sync(TestUser user, String hub, Map<String, Object> batch) {
        MvcTestResult result = api.post(hub, user.accessToken(), batch);
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    /** Every entry that isn't deleted, from the last week to tomorrow. */
    private List<JsonNode> entries(TestUser user) {
        LocalDate today = LocalDate.now(SYDNEY);
        MvcTestResult result =
                api.get("/api/v1/entries?from=" + today.minusDays(7) + "&to=" + today.plusDays(1), user.accessToken());
        assertThat(result).hasStatusOk();
        return api.body(result).get("entries").valueStream().toList();
    }

    private List<String> weights(TestUser user) {
        return entries(user).stream()
                .map(e -> e.get("measurement")
                        .get("value")
                        .decimalValue()
                        .stripTrailingZeros()
                        .toPlainString())
                .toList();
    }

    private static String link(TestUser user, String externalId) {
        return ownerJdbc()
                .queryForObject(
                        "select link from app.external_ref where user_id = ? and external_id = ?",
                        String.class,
                        user.id(),
                        externalId);
    }

    private static String entityOf(TestUser user, String externalId) {
        return ownerJdbc()
                .queryForObject(
                        "select entity_id::text from app.external_ref where user_id = ? and external_id = ?",
                        String.class,
                        user.id(),
                        externalId);
    }

    private static Map<String, Object> batch(Object... keysAndValues) {
        Map<String, Object> batch = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            batch.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return batch;
    }

    private static Map<String, Object> weight(String id, String version, Instant at, double kg, String app) {
        return measurement("weight", id, version, at, kg, app);
    }

    private static Map<String, Object> measurement(
            String type, String id, String version, Instant at, double value, String app) {
        return batch(
                "recordType", type,
                "externalId", id,
                "version", version,
                "at", at.toString(),
                "value", value,
                "dataOrigin", app,
                "device", "Scale");
    }
}
