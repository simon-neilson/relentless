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
 * Workouts, and nights of sleep, from different apps that overlap: the longer counts, settled on the
 * server across syncs and hubs; and of each app's daily totals, the largest of each type (FR-DEV-06,
 * D74). All figures and apps are made up.
 */
class SessionsFromSeveralAppsIntegrationTest extends IntegrationTest {

    private static final String HEALTH_CONNECT = "/api/v1/sync/health-connect";
    private static final String APPLE_HEALTH = "/api/v1/sync/healthkit";
    private static final ZoneId SYDNEY = ZoneId.of("Australia/Sydney");
    private static final String WATCH_APP = "com.example.watch";
    private static final String PHONE_APP = "com.example.phone";

    private final Instant at = Instant.now().truncatedTo(ChronoUnit.SECONDS).minus(Duration.ofHours(4));

    @Test
    void aLongerWorkoutFromAnotherAppWinsEvenInALaterSync() {
        TestUser user = consentedUser();
        syncExercises(user, HEALTH_CONNECT, walk("w-phone", "v1", at, minutes(30), PHONE_APP));

        JsonNode result = syncExercises(
                user, HEALTH_CONNECT, walk("w-watch", "v1", at.minus(Duration.ofMinutes(5)), minutes(45), WATCH_APP));

        assertThat(result.get("created").intValue()).isEqualTo(1);
        assertThat(activityMinutes(user)).containsExactly(45);
        assertThat(link(user, "w-phone")).isEqualTo("outranked");
        assertThat(link(user, "w-watch")).isEqualTo("own");
        assertThat(entityOf(user, "w-phone")).isEqualTo(entityOf(user, "w-watch"));
    }

    @Test
    void aShorterWorkoutArrivingLaterLosesAndSaysSo() {
        TestUser user = consentedUser();
        syncExercises(user, HEALTH_CONNECT, walk("w-watch", "v1", at, minutes(45), WATCH_APP));

        JsonNode result = syncExercises(user, HEALTH_CONNECT, walk("w-phone", "v1", at, minutes(30), PHONE_APP));

        assertThat(result.get("created").intValue()).isZero();
        assertThat(result.get("merged").intValue()).isEqualTo(1);
        assertThat(activityMinutes(user)).containsExactly(45);
    }

    @Test
    void workoutsFromOneAppOrApartAllCount() {
        TestUser user = consentedUser();

        syncExercises(
                user,
                HEALTH_CONNECT,
                walk("w-1", "v1", at, minutes(30), WATCH_APP),
                walk("w-2", "v1", at.plus(Duration.ofMinutes(20)), minutes(30), WATCH_APP),
                walk("w-3", "v1", at.plus(Duration.ofMinutes(90)), minutes(20), PHONE_APP));

        assertThat(activityMinutes(user)).containsExactlyInAnyOrder(30, 30, 20);
    }

    @Test
    void whenTheWinnerIsDeletedTheWorkoutItBeatCountsAgain() {
        TestUser user = consentedUser();
        syncExercises(user, HEALTH_CONNECT, walk("w-phone", "v1", at, minutes(30), PHONE_APP));
        syncExercises(user, HEALTH_CONNECT, walk("w-watch", "v1", at, minutes(45), WATCH_APP));

        JsonNode result = sync(user, HEALTH_CONNECT, batch("deletions", List.of(Map.of("externalId", "w-watch"))));

        assertThat(result.get("deleted").intValue()).isEqualTo(1);
        assertThat(activityMinutes(user)).containsExactly(30);
        assertThat(link(user, "w-phone")).isEqualTo("own");
    }

    @Test
    void aWorkoutThatShrinksLetsTheOneItBeatCountInstead() {
        TestUser user = consentedUser();
        syncExercises(
                user,
                HEALTH_CONNECT,
                walk("w-phone", "v1", at, minutes(30), PHONE_APP),
                walk("w-watch", "v1", at, minutes(45), WATCH_APP));
        assertThat(activityMinutes(user)).containsExactly(45);

        syncExercises(user, HEALTH_CONNECT, walk("w-watch", "v2", at, minutes(20), WATCH_APP));

        assertThat(activityMinutes(user)).containsExactly(30);
        assertThat(link(user, "w-watch")).isEqualTo("outranked");
    }

    @Test
    void aWorkoutTheUserDeletedStaysDeleted() {
        TestUser user = consentedUser();
        syncExercises(user, HEALTH_CONNECT, walk("w-phone", "v1", at, minutes(30), PHONE_APP));
        String id = activities(user).getFirst().get("id").stringValue();
        assertThat(api.delete("/api/v1/entries/" + id, user.accessToken(), null))
                .hasStatus2xxSuccessful();

        syncExercises(user, HEALTH_CONNECT, walk("w-watch", "v1", at, minutes(20), WATCH_APP));

        // Their choice stands, and it takes no part: the shorter one from the other app counts.
        assertThat(activityMinutes(user)).containsExactly(20);
    }

    @Test
    void aLongerNightFromAnotherAppWinsAndTheOtherComesBackWhenItGoes() {
        TestUser user = consentedUser();
        Instant night = at.minus(Duration.ofHours(10));
        syncSleep(user, HEALTH_CONNECT, sleep("s-phone", "v1", night, Duration.ofHours(7), PHONE_APP));
        syncSleep(
                user,
                HEALTH_CONNECT,
                sleep("s-watch", "v1", night.minus(Duration.ofMinutes(20)), Duration.ofHours(8), WATCH_APP));

        assertThat(sleepOrigins(user)).containsExactly(WATCH_APP);
        assertThat(link(user, "s-phone")).isEqualTo("outranked");

        sync(user, HEALTH_CONNECT, batch("deletions", List.of(Map.of("externalId", "s-watch"))));

        assertThat(sleepOrigins(user)).containsExactly(PHONE_APP);
        assertThat(link(user, "s-phone")).isEqualTo("own");
    }

    @Test
    void aNightStoredBeforeRecordsWereHeldIsRebuiltSoItCanComeBack() {
        TestUser user = consentedUser();
        Instant night = at.minus(Duration.ofHours(10));
        syncSleep(user, HEALTH_CONNECT, sleep("s-phone", "v1", night, Duration.ofHours(7), PHONE_APP));
        ownerJdbc().update("update app.external_ref set held_record = null where user_id = ?", user.id());

        syncSleep(user, HEALTH_CONNECT, sleep("s-watch", "v1", night, Duration.ofHours(8), WATCH_APP));
        sync(user, HEALTH_CONNECT, batch("deletions", List.of(Map.of("externalId", "s-watch"))));

        assertThat(sleepOrigins(user)).containsExactly(PHONE_APP);
    }

    @Test
    void sessionsFromEachHubAreWeighedTogetherAndDisconnectingOneBringsTheOtherBack() {
        TestUser user = consentedUser();
        Instant night = at.minus(Duration.ofHours(10));
        syncSleep(user, APPLE_HEALTH, sleep("A1-sleep", "v1", night, Duration.ofHours(7), PHONE_APP + ".ios"));
        syncExercises(user, APPLE_HEALTH, walk("A1-walk", "v1", at, minutes(30), PHONE_APP + ".ios"));
        syncSleep(user, HEALTH_CONNECT, sleep("hc-sleep", "v1", night, Duration.ofHours(8), WATCH_APP));
        syncExercises(user, HEALTH_CONNECT, walk("hc-walk", "v1", at, minutes(45), WATCH_APP));
        assertThat(sleepOrigins(user)).containsExactly(WATCH_APP);
        assertThat(activityMinutes(user)).containsExactly(45);

        assertThat(api.delete(HEALTH_CONNECT + "?deleteData=true", user.accessToken(), null))
                .hasStatusOk();

        assertThat(sleepOrigins(user)).containsExactly(PHONE_APP + ".ios");
        assertThat(activities(user)).singleElement().satisfies(entry -> {
            assertThat(entry.get("activity").get("durationMin").intValue()).isEqualTo(30);
            assertThat(entry.get("source").stringValue()).isEqualTo("APPLE_HEALTH");
        });
    }

    @Test
    void eachDailyTotalComesFromTheAppWithTheLargest() {
        TestUser user = consentedUser();
        LocalDate yesterday = LocalDate.now(SYDNEY).minusDays(1);
        Instant asOf = yesterday.plusDays(1).atStartOfDay(SYDNEY).toInstant();

        sync(
                user,
                HEALTH_CONNECT,
                batch(
                        "days",
                        List.of(batch(
                                "date", yesterday.toString(),
                                "asOf", asOf.toString(),
                                "apps",
                                        List.of(
                                                batch("dataOrigin", WATCH_APP, "steps", 9_600, "totalKcal", 2_400.0),
                                                batch(
                                                        "dataOrigin",
                                                        PHONE_APP,
                                                        "steps",
                                                        7_200,
                                                        "totalKcal",
                                                        2_650.0))))));

        JsonNode day = api.body(api.get("/api/v1/entries?from=" + yesterday + "&to=" + yesterday, user.accessToken()))
                .get("entries")
                .get(0)
                .get("activity");
        assertThat(day.get("steps").intValue()).isEqualTo(9_600);
        assertThat(day.get("sourceApp").stringValue()).isEqualTo(PHONE_APP + "," + WATCH_APP);
    }

    // --- Helpers ---

    private TestUser consentedUser() {
        return Consents.consentedUser(api);
    }

    @SafeVarargs
    private JsonNode syncExercises(TestUser user, String hub, Map<String, Object>... exercises) {
        return sync(user, hub, batch("exercises", List.of(exercises)));
    }

    @SafeVarargs
    private JsonNode syncSleep(TestUser user, String hub, Map<String, Object>... nights) {
        return sync(user, hub, batch("sleep", List.of(nights)));
    }

    private JsonNode sync(TestUser user, String hub, Map<String, Object> batch) {
        MvcTestResult result = api.post(hub, user.accessToken(), batch);
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    /** Every activity entry that isn't deleted, from the last week to tomorrow. */
    private List<JsonNode> activities(TestUser user) {
        LocalDate today = LocalDate.now(SYDNEY);
        MvcTestResult result =
                api.get("/api/v1/entries?from=" + today.minusDays(7) + "&to=" + today.plusDays(1), user.accessToken());
        assertThat(result).hasStatusOk();
        return api.body(result)
                .get("entries")
                .valueStream()
                .filter(e -> e.hasNonNull("activity"))
                .toList();
    }

    private List<Integer> activityMinutes(TestUser user) {
        return activities(user).stream()
                .map(e -> e.get("activity").get("durationMin").intValue())
                .toList();
    }

    private static List<String> sleepOrigins(TestUser user) {
        return ownerJdbc()
                .queryForList(
                        "select data_origin from app.sleep_session where user_id = ? order by start_at",
                        String.class,
                        user.id());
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

    private static Duration minutes(int minutes) {
        return Duration.ofMinutes(minutes);
    }

    private static Map<String, Object> walk(String id, String version, Instant start, Duration length, String app) {
        return batch(
                "externalId",
                id,
                "version",
                version,
                "startAt",
                start.toString(),
                "endAt",
                start.plus(length).toString(),
                "exerciseType",
                "WALKING",
                "totalKcal",
                4.0 * length.toMinutes(),
                "dataOrigin",
                app,
                "device",
                "Watch");
    }

    private static Map<String, Object> sleep(String id, String version, Instant start, Duration length, String app) {
        Instant end = start.plus(length);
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
                List.of(Map.of("stage", "light", "startAt", start.toString(), "endAt", end.toString())),
                "dataOrigin",
                app,
                "device",
                "Watch");
    }
}
