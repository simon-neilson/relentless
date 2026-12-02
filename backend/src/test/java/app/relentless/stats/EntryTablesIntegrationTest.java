package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * The stats service over the entries model's real tables (M4): logged through {@code /entries},
 * read back as daily totals, with row-level security in force.
 */
class EntryTablesIntegrationTest extends IntegrationTest {

    // Well in the past, so these days have closed on their own.
    private static final LocalDate D1 = LocalDate.of(2026, 3, 2);
    private static final LocalDate D2 = D1.plusDays(1);
    private static final LocalDate D3 = D1.plusDays(2);

    private TestUser user;

    @BeforeEach
    void user() {
        user = Consents.consentedUser(api);
        api.patch("/api/v1/settings", user.accessToken(), Map.of("bmr.startKcal", 2000, "bmr.smoothingBeta", 1));
    }

    @Test
    void dailyTotalsComeFromLoggedEntries() {
        log(
                food(D1, "Porridge", 400, 15, "PRECISE"),
                food(D1, "Chicken and rice", 900, 60, "ESTIMATED"),
                activity(D1, "walk", 250, 3000),
                activity(D1, "gym", 300, null),
                measurement(D1, "weight", 100.0),
                food(D2, "Toast", 300, 10, "PRECISE"));

        JsonNode day = get("/api/v1/stats/days/" + D1);
        assertThat(day.get("status").stringValue()).isEqualTo("CLOSED");
        assertThat(day.get("intake").get("kcal").doubleValue()).isEqualTo(1300);
        assertThat(day.get("intake").get("proteinG").doubleValue()).isEqualTo(75);
        assertThat(day.get("activeKcal").doubleValue()).isEqualTo(550);
        assertThat(day.get("steps").doubleValue()).isEqualTo(3000);
        assertThat(day.get("weight").get("value").doubleValue()).isEqualTo(100);
        assertThat(day.get("weight").get("unit").stringValue()).isEqualTo("kg");
        // No weigh-in change yet, so B is the starting estimate: 1,300 − (2,000 + 550).
        assertThat(day.get("balance").doubleValue()).isEqualTo(-1250);

        JsonNode mix = get("/api/v1/stats?metric=intake.kcal&window=range:" + D1 + ".." + D1 + "&aggregation=sum")
                .get("provenanceMix");
        assertThat(mix.get("estimated").doubleValue()).isCloseTo(900.0 / 1300, within(0.001));

        JsonNode workouts =
                get("/api/v1/stats?metric=workouts.count&window=range:" + D1 + ".." + D2 + "&aggregation=sum");
        assertThat(workouts.get("value").doubleValue()).isEqualTo(1);
    }

    @Test
    void aGymDayCountsOnceHoweverItWasRecorded() {
        // D1: gym logged by hand, and the watch's strength workout for the same visit.
        // D2: only the watch's weightlifting. D3: a walk, which isn't the gym.
        log(activity(D1, "gym", 300, null), activity(D3, "walk", 150, 2000), food(D3, "Toast", 300, 10, "PRECISE"));
        watchWorkout(D1, "strength_training");
        watchWorkout(D2, "weightlifting");

        String window = "&window=range:" + D1 + ".." + D3;
        JsonNode days = get("/api/v1/stats?metric=gym.days" + window + "&aggregation=sum");
        assertThat(days.get("value").doubleValue()).isEqualTo(2);
        assertThat(days.get("unit").stringValue()).isEqualTo("days");
        // Workouts still count each one, the watch's included.
        JsonNode workouts = get("/api/v1/stats?metric=workouts.count" + window + "&aggregation=sum");
        assertThat(workouts.get("value").doubleValue()).isEqualTo(3);
    }

    @Test
    void todaysGymSessionCountsBeforeTheDayCloses() {
        LocalDate today = LocalDate.parse(get("/api/v1/stats?metric=gym.days&window=last:1&aggregation=sum")
                .get("window")
                .get("to")
                .stringValue());
        log(activity(today, "gym", 300, null));

        // Today is still open, yet the session is a gym day already: on the trend and in the sum.
        JsonNode trend = get("/api/v1/trends?metric=gym.days&window=last:7");
        JsonNode last = trend.get("series").get(trend.get("series").size() - 1);
        assertThat(last.get("date").stringValue()).isEqualTo(today.toString());
        assertThat(last.get("value").doubleValue()).isEqualTo(1);
        assertThat(get("/api/v1/stats?metric=gym.days&window=last:7&aggregation=sum")
                        .get("value")
                        .doubleValue())
                .isEqualTo(1);
    }

    @Test
    void aWorkoutTheWatchRecordedCountsWhateverItIsCalled() {
        // FR-ACT-05. D1: the watch's run, beside its totals for the day. D2: a game of soccer, and a
        // walk the watch recorded on its own. D3: a session of a type nobody has listed.
        deviceDay(D1);
        watchWorkout(D1, "running");
        watchWorkout(D2, "soccer");
        watchWorkout(D2, "walking");
        watchWorkout(D3, "underwater_hockey");

        String window = "&window=range:" + D1 + ".." + D3;
        // The run, the game and the unlisted session. Not the walk, and not the day's totals.
        JsonNode workouts = get("/api/v1/stats?metric=workouts.count" + window + "&aggregation=sum");
        assertThat(workouts.get("value").doubleValue()).isEqualTo(3);
        // None of them is the gym.
        JsonNode gymDays = get("/api/v1/stats?metric=gym.days" + window + "&aggregation=sum");
        assertThat(gymDays.get("value").doubleValue()).isEqualTo(0);
    }

    @Test
    void aGameTypedInChatCountsAsTheWatchsDoes() {
        // Soccer and a run by the hub's name are workouts when typed too. Gardening is activity
        // that isn't one.
        log(
                activity(D1, "soccer", 500, null),
                activity(D1, "gardening", 200, null),
                activity(D2, "running", 300, null));

        JsonNode workouts =
                get("/api/v1/stats?metric=workouts.count&window=range:" + D1 + ".." + D2 + "&aggregation=sum");
        assertThat(workouts.get("value").doubleValue()).isEqualTo(2);
    }

    @Test
    void aDayWithOnlyTheWatchsDataHasNoIntake() {
        // D1: only the watch's day, closed on its own. D2: food logged. D3: closed by hand with
        // nothing logged, a fasting day.
        deviceDay(D1);
        log(food(D2, "Toast", 300, 10, "PRECISE"));
        api.post("/api/v1/days/" + D3 + "/close", user.accessToken(), Map.of());

        JsonNode watchOnly = get("/api/v1/stats/days/" + D1);
        assertThat(watchOnly.get("status").stringValue()).isEqualTo("CLOSED");
        assertThat(watchOnly.get("intake").isNull()).isTrue();
        assertThat(watchOnly.get("activeKcal").doubleValue()).isEqualTo(400);
        assertThat(watchOnly.get("balance").isNull()).isTrue();

        JsonNode fasting = get("/api/v1/stats/days/" + D3);
        assertThat(fasting.get("balance").doubleValue()).isEqualTo(-2000);

        String window = "&window=range:" + D1 + ".." + D3;
        JsonNode mean = get("/api/v1/stats?metric=intake.kcal" + window + "&aggregation=mean");
        assertThat(mean.get("value").doubleValue()).isEqualTo(150);
        assertThat(mean.get("daysUsed").intValue()).isEqualTo(2);
        assertThat(mean.get("coverage").doubleValue()).isCloseTo(2.0 / 3, within(0.001));
        JsonNode protein =
                get("/api/v1/stats?metric=intake.protein&window=range:" + D1 + ".." + D1 + "&aggregation=sum");
        assertThat(protein.get("value").isNull()).isTrue();

        JsonNode chart = get("/api/v1/trends/body-energy?window=range:" + D1 + ".." + D3);
        assertThat(chart.get("days").get(0).get("logged").booleanValue()).isFalse();
        assertThat(chart.get("days").get(1).get("logged").booleanValue()).isTrue();
        assertThat(chart.get("days").get(2).get("logged").booleanValue()).isTrue();
    }

    /** The device's totals for a day, which are never a workout. */
    private void deviceDay(LocalDate on) {
        ownerJdbc()
                .update(
                        "insert into app.activity_entry (id, user_id, occurred_on, type, description, steps,"
                                + " active_kcal, source, provenance, confidence) values (?, ?, ?, 'device_day',"
                                + " 'Watch', 6000, 400, 'HEALTH_CONNECT', 'PRECISE', 1)",
                        UUID.randomUUID(),
                        user.id(),
                        on);
    }

    private void watchWorkout(LocalDate on, String type) {
        ownerJdbc()
                .update(
                        "insert into app.activity_entry (id, user_id, occurred_on, type, description, duration_min,"
                                + " active_kcal, source, provenance, confidence) values (?, ?, ?, ?, 'Watch', 60,"
                                + " 250, 'HEALTH_CONNECT', 'PRECISE', 1)",
                        UUID.randomUUID(),
                        user.id(),
                        on,
                        type);
    }

    @Test
    void eachSourceCountsAsItsSettingSays() {
        log(food(D1, "Lunch", 1500, 50, "PRECISE"), activity(D1, "walk", 200, 3000));
        UUID id = UUID.randomUUID();
        ownerJdbc()
                .update(
                        "insert into app.activity_entry (id, user_id, occurred_on, type, description, steps, active_kcal,"
                                + " source, provenance, confidence) values (?, ?, ?, 'steps', 'Watch', 8000, 500,"
                                + " 'HEALTH_CONNECT', 'PRECISE', 1)",
                        id,
                        user.id(),
                        D1);

        JsonNode day = get("/api/v1/stats/days/" + D1);
        // Added, the default: the logged walk's 200 (no weigh-in, so the steps have no kcal), with the
        // device's all-day 500 as a floor, which it's above.
        assertThat(day.get("activeKcal").doubleValue()).isEqualTo(500);
        assertThat(day.get("steps").doubleValue()).isEqualTo(8000);

        // Highest: the larger of the device's 500 and the walk's 200, never both.
        api.patch("/api/v1/settings", user.accessToken(), Map.of("activity.activeKcalSource", "highest"));
        assertThat(get("/api/v1/stats/days/" + D1).get("activeKcal").doubleValue())
                .isEqualTo(500);

        api.patch("/api/v1/settings", user.accessToken(), Map.of("activity.activeKcalSource", "deviceWhenAvailable"));
        assertThat(get("/api/v1/stats/days/" + D1).get("activeKcal").doubleValue())
                .isEqualTo(500);

        api.patch("/api/v1/settings", user.accessToken(), Map.of("activity.activeKcalSource", "logged"));
        assertThat(get("/api/v1/stats/days/" + D1).get("activeKcal").doubleValue())
                .isEqualTo(200);
    }

    @Test
    void stepsBurnByTheDistanceAndFloorsTheDeviceGives() {
        log(food(D1, "Lunch", 1500, 50, "PRECISE"), measurement(D1, "weight", 90.0));
        // A device day: 10,000 steps over 8 km, 10 floors climbed, and a low all-day active figure.
        ownerJdbc()
                .update(
                        "insert into app.activity_entry (id, user_id, occurred_on, type, description, steps,"
                                + " distance_km, active_kcal, source, provenance, confidence, assumptions)"
                                + " values (?, ?, ?, 'device_day', 'Health Connect sync', 10000, 8, 120,"
                                + " 'HEALTH_CONNECT', 'PRECISE', 1, ?)",
                        UUID.randomUUID(),
                        user.id(),
                        D1,
                        new String[] {"Total calories 2900 kcal", "Floors climbed 10"});

        // 8 km × 0.5 kcal per km per kg × 90 kg = 360, plus 10 floors × 0.027 × 90 = 24.3.
        JsonNode day = get("/api/v1/stats/days/" + D1);
        assertThat(day.get("activeKcal").doubleValue()).isCloseTo(384.3, within(0.5));
        // Reported on its own as the steps category, for the day and for reports.
        assertThat(day.get("activeParts").get("stepsKcal").doubleValue()).isCloseTo(384.3, within(0.5));
        assertThat(day.get("activeParts").get("workoutsKcal").doubleValue()).isZero();
        assertThat(day.get("activeParts").get("otherKcal").doubleValue()).isZero();
        JsonNode steps = get("/api/v1/stats?metric=energy.steps&window=range:" + D1 + ".." + D1 + "&aggregation=sum");
        assertThat(steps.get("value").doubleValue()).isCloseTo(384.3, within(0.5));
    }

    @Test
    void aBackfilledActivityStepsAsideOnceTheDeviceHasTheDay() {
        log(food(D1, "Lunch", 1500, 50, "PRECISE"));
        insertActivity(D1, "usual_activity", 9000, 400, "ESTIMATE");

        JsonNode day = get("/api/v1/stats/days/" + D1);
        assertThat(day.get("activeKcal").doubleValue()).isEqualTo(400);
        assertThat(day.get("steps").doubleValue()).isEqualTo(9000);

        // Health Connect syncs the day afterwards: its figures count, and the estimate's don't.
        insertActivity(D1, "device_day", 5000, 150, "HEALTH_CONNECT");

        day = get("/api/v1/stats/days/" + D1);
        assertThat(day.get("activeKcal").doubleValue()).isEqualTo(150);
        assertThat(day.get("steps").doubleValue()).isEqualTo(5000);
    }

    @Test
    void theEnergyBreakdownsListEachEntry() {
        log(
                food(D1, "Porridge", 400, 15, "PRECISE"),
                food(D1, "Chicken and rice", 900, 60, "ESTIMATED"),
                activity(D1, "walk", 200, null));
        insertActivity(D1, "device_day", 6000, 500, "HEALTH_CONNECT");

        // Added, the default: no steps worth kcal (no weigh-in), no workouts, and other activities of
        // 500: the walk's 200 and the 300 more the devices saw all day.
        JsonNode active = get("/api/v1/stats/explain?figure=energy.active&date=" + D1);
        assertThat(active.get("value").doubleValue()).isEqualTo(500);
        assertThat(active.get("parts").findValuesAsString("label"))
                .containsExactly("Steps", "Workouts", "Other activities", "walk", "More your devices saw");
        assertThat(active.get("parts").get(2).get("value").doubleValue()).isEqualTo(500);
        assertThat(active.get("parts").get(4).get("value").doubleValue()).isEqualTo(300);
        assertThat(active.get("summary").stringValue()).contains("= 500 kcal");
        JsonNode parts = get("/api/v1/stats/days/" + D1).get("activeParts");
        assertThat(parts.get("otherKcal").doubleValue()).isEqualTo(500);
        JsonNode other = get("/api/v1/stats?metric=energy.other&window=range:" + D1 + ".." + D1 + "&aggregation=sum");
        assertThat(other.get("value").doubleValue()).isEqualTo(500);

        JsonNode eaten = get("/api/v1/stats/explain?figure=energy.intake&date=" + D1);
        assertThat(eaten.get("value").doubleValue()).isEqualTo(1300);
        assertThat(eaten.get("parts").get(0).get("value").doubleValue()).isEqualTo(1300);
        assertThat(eaten.get("parts").findValuesAsString("label")).contains("Porridge", "Chicken and rice");
        assertThat(eaten.get("summary").stringValue()).contains("1,300 kcal in 2 entries");

        // A closed day: the whole resting burn, and the arithmetic adds up.
        JsonNode balance = get("/api/v1/stats/explain?figure=energy.balance&date=" + D1);
        // The day's burn in its four categories: resting burn, then steps, workouts and other activities.
        assertThat(balance.get("parts").findValuesAsString("label"))
                .containsExactly(
                        "Eaten",
                        "− Resting burn",
                        "− Active burn",
                        "Steps",
                        "Workouts",
                        "Other activities",
                        "= Deficit");
        assertThat(balance.get("parts").get(5).get("value").doubleValue()).isEqualTo(500);
        assertThat(balance.get("parts").get(6).get("value").doubleValue()).isEqualTo(1200);
    }

    private void insertActivity(LocalDate date, String type, int steps, int kcal, String source) {
        ownerJdbc()
                .update(
                        "insert into app.activity_entry (id, user_id, occurred_on, type, description, steps, active_kcal,"
                                + " source, provenance, confidence) values (?, ?, ?, ?, 'Test', ?, ?, ?, 'PRECISE', 1)",
                        UUID.randomUUID(),
                        user.id(),
                        date,
                        type,
                        steps,
                        kcal,
                        source);
    }

    @Test
    void deletedEntriesAndReopenedDaysAreLeftOut() {
        JsonNode logged = api.body(log(food(D1, "Pie", 600, 20, "PRECISE"), food(D1, "Apple", 100, 0, "PRECISE")));
        String pie = logged.get("entries").get(0).get("id").stringValue();
        api.delete("/api/v1/entries/" + pie, user.accessToken(), null);

        assertThat(get("/api/v1/stats/days/" + D1).get("intake").get("kcal").doubleValue())
                .isEqualTo(100);

        api.post("/api/v1/days/" + D1 + "/reopen", user.accessToken(), Map.of());
        JsonNode reopened = get("/api/v1/stats/days/" + D1);
        assertThat(reopened.get("status").stringValue()).isEqualTo("OPEN");
        assertThat(reopened.get("partial").booleanValue()).isTrue();
        JsonNode mean = get("/api/v1/stats?metric=intake.kcal&window=range:" + D1 + ".." + D1 + "&aggregation=mean");
        assertThat(mean.get("value").isNull()).isTrue();
    }

    @Test
    void reconstructedDaysAreMarkedAndCountForLess() {
        log(food(D1, "Pub meal", 1800, 40, "RECONSTRUCTED"));

        JsonNode chart = get("/api/v1/trends/body-energy?window=range:" + D1 + ".." + D1);
        assertThat(chart.get("days").get(0).get("status").stringValue()).isEqualTo("RECONSTRUCTED");
        assertThat(chart.get("days").get(0).get("reconstructed").booleanValue()).isTrue();
        JsonNode stat = get("/api/v1/stats?metric=intake.kcal&window=range:" + D1 + ".." + D1 + "&aggregation=mean");
        assertThat(stat.get("coverage").doubleValue()).isEqualTo(0.5);
    }

    @Test
    void weightTrendFromLoggedWeighInsAndDefinitionChangesRestartIt() {
        log(measurement(D1, "weight", 100.0), measurement(D2, "weight", 99.0), measurement(D1, "waist", 100.0));

        assertThat(get("/api/v1/stats/days/" + D2).get("weight").get("trend").doubleValue())
                .isCloseTo(99.9, within(1e-9));

        String waistId = type("waist").get("id").stringValue();
        api.patch(
                "/api/v1/measurement-types/" + waistId,
                user.accessToken(),
                Map.of(
                        "definition",
                        Map.of("what", "At the navel", "how", "Relaxed", "timing", "Morning", "equipment", "Tape")));
        log(measurement(D3, "waist", 90.0));

        JsonNode trend = get("/api/v1/trends?metric=measurement.waist.trend&window=range:" + D1 + ".." + D3);
        assertThat(trend.get("latest").doubleValue()).isEqualTo(90);
    }

    @Test
    void overridesGiveTheEffectiveValues() {
        JsonNode logged = api.body(log(
                food(D1, "Lunch", 1500, 50, "PRECISE"),
                activity(D1, "walk", 200, 3000),
                measurement(D1, "weight", 100.0),
                measurement(D2, "weight", 120.0)));
        String badReading = logged.get("entries").get(3).get("id").stringValue();

        override(
                Map.of("date", D1, "metric", "STEPS", "mode", "ADD", "value", 4000, "reason", "Watch in the golf bag"));
        override(Map.of(
                "date", D1, "metric", "ACTIVE_KCAL", "mode", "REPLACE", "value", 700, "reason", "Watch was off"));
        override(Map.of(
                "date",
                D2,
                "metric",
                "MEASUREMENT",
                "mode",
                "EXCLUDE",
                "targetEntryId",
                badReading,
                "reason",
                "Wrong scale"));

        JsonNode day = get("/api/v1/stats/days/" + D1);
        assertThat(day.get("steps").doubleValue()).isEqualTo(7000);
        assertThat(day.get("activeKcal").doubleValue()).isEqualTo(700);
        // The override stands whichever source the engine is set to use.
        api.patch("/api/v1/settings", user.accessToken(), Map.of("activity.activeKcalSource", "device"));
        assertThat(get("/api/v1/stats/days/" + D1).get("activeKcal").doubleValue())
                .isEqualTo(700);

        JsonNode d2 = get("/api/v1/stats/days/" + D2);
        assertThat(d2.get("weight").get("value").doubleValue()).isEqualTo(100);
        assertThat(d2.get("weight").get("trend").doubleValue()).isEqualTo(100);
    }

    private void override(Map<String, Object> body) {
        assertThat(api.post("/api/v1/overrides", user.accessToken(), body)).hasStatus2xxSuccessful();
    }

    @Test
    void anotherUserSeesNothing() {
        log(food(D1, "Lunch", 1500, 50, "PRECISE"), measurement(D1, "weight", 100.0));
        TestUser other = Consents.consentedUser(api);

        JsonNode day = api.body(api.get("/api/v1/stats/days/" + D1, other.accessToken()));
        assertThat(day.get("intake").isNull()).isTrue();
        assertThat(day.get("weight").get("value").isNull()).isTrue();
    }

    private JsonNode type(String key) {
        for (JsonNode type : api.body(api.get("/api/v1/measurement-types", user.accessToken()))
                .get("types")) {
            if (type.get("key").stringValue().equals(key)) {
                return type;
            }
        }
        throw new AssertionError("No type " + key);
    }

    @SafeVarargs
    private org.springframework.test.web.servlet.assertj.MvcTestResult log(Map<String, Object>... entries) {
        return api.post("/api/v1/entries", user.accessToken(), Map.of("entries", List.of(entries)));
    }

    private static Map<String, Object> food(
            LocalDate on, String description, int kcal, int protein, String provenance) {
        return Map.of(
                "kind", "FOOD",
                "occurredOn", on,
                "description", description,
                "provenance", provenance,
                "food", Map.of("kcal", kcal, "proteinG", protein));
    }

    private static Map<String, Object> activity(LocalDate on, String type, int kcal, Integer steps) {
        Map<String, Object> fields = new HashMap<>(Map.of("type", type, "activeKcal", kcal));
        if (steps != null) {
            fields.put("steps", steps);
        }
        return Map.of("kind", "ACTIVITY", "occurredOn", on, "description", type, "activity", fields);
    }

    private static Map<String, Object> measurement(LocalDate on, String key, double value) {
        return Map.of("kind", "MEASUREMENT", "occurredOn", on, "measurement", Map.of("typeKey", key, "value", value));
    }

    private JsonNode get(String path) {
        return api.body(api.get(path, user.accessToken()));
    }
}
