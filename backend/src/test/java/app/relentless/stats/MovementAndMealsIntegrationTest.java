package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import app.relentless.support.WaitingValues;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Meals as a measure (FR-GOAL-12) and the movement measures (FR-ACT-06), over the real tables. All
 * figures are made up.
 */
class MovementAndMealsIntegrationTest extends IntegrationTest {

    // Well in the past, so these days have closed on their own.
    private static final LocalDate D1 = LocalDate.of(2026, 3, 2);
    private static final LocalDate D2 = D1.plusDays(1);
    private static final LocalDate D3 = D1.plusDays(2);
    private static final String WINDOW = "&window=range:" + D1 + ".." + D3;
    private static final ZoneId ZONE = ZoneId.of(TestApi.TIMEZONE);

    private TestUser user;

    @BeforeEach
    void user() {
        user = Consents.consentedUser(api);
    }

    @Test
    void mealsCountBreakfastLunchAndDinner() {
        // D1: breakfast, lunch and a snack. D2: two dinner entries and a drink. D3: only a walk, so
        // no food logged at all.
        log(
                food(D1, "BREAKFAST"),
                food(D1, "LUNCH"),
                food(D1, "SNACK"),
                food(D2, "DINNER"),
                food(D2, "DINNER"),
                food(D2, "DRINK"),
                activity(D3, "walk", null, null));

        Map<String, Double> count = series("meals.count");
        assertThat(count).isEqualTo(Map.of(D1.toString(), 2.0, D2.toString(), 1.0));
        JsonNode sum = get("/api/v1/stats?metric=meals.count" + WINDOW + "&aggregation=sum");
        assertThat(sum.get("value").doubleValue()).isEqualTo(3);
        assertThat(sum.get("unit").stringValue()).isEqualTo("meals");

        // Each meal on its own: days with it, out of the days with food logged.
        assertThat(series("meals.breakfast")).isEqualTo(Map.of(D1.toString(), 1.0, D2.toString(), 0.0));
        assertThat(get("/api/v1/stats?metric=meals.dinner" + WINDOW + "&aggregation=sum")
                        .get("value")
                        .doubleValue())
                .isEqualTo(1);
    }

    @Test
    void sessionsGiveActiveMinutesRunsAndSport() {
        // D1: the watch's 30-minute 5 km run and a 20-minute walk, guided breathing that isn't
        // movement, and a gym session typed in chat. D2: a game of soccer typed in chat and a slow
        // 6 km run on the watch. D3: the watch's totals only.
        deviceDay(D1);
        watch(D1, "running", 30, 5.0);
        watch(D1, "walking", 20, 1.5);
        watch(D1, "guided_breathing", 10, null);
        log(activity(D1, "gym", 45, null), activity(D2, "soccer", 90, null));
        watch(D2, "running", 42, 6.0);
        deviceDay(D3);

        // 30 + 20 + 45; 90 + 42; nothing on D3, which still has a figure: 0.
        assertThat(series("activity.activeMinutes"))
                .isEqualTo(Map.of(D1.toString(), 95.0, D2.toString(), 132.0, D3.toString(), 0.0));

        assertThat(stat("runs.count", "sum")).isEqualTo(2);
        assertThat(stat("runs.distanceKm", "sum")).isEqualTo(11);
        assertThat(stat("runs.minutes", "sum")).isEqualTo(72);
        assertThat(stat("runs.longestKm", "max")).isEqualTo(6);
        // 6 min/km on D1, 7 on D2.
        assertThat(series("runs.paceMinPerKm")).isEqualTo(Map.of(D1.toString(), 6.0, D2.toString(), 7.0));
        assertThat(stat("sport.minutes", "sum")).isEqualTo(90);
    }

    @Test
    void aDayWithNoActivityHasNoMovementFigures() {
        // Food only: nothing to work from, so no data rather than zero.
        log(food(D1, "LUNCH"));

        JsonNode minutes = get("/api/v1/stats?metric=activity.activeMinutes" + WINDOW + "&aggregation=sum");
        assertThat(minutes.get("value").isNull()).isTrue();
        assertThat(minutes.get("coverage").doubleValue()).isZero();
        JsonNode hours = get("/api/v1/stats?metric=activity.activeHours" + WINDOW + "&aggregation=sum");
        assertThat(hours.get("value").isNull()).isTrue();
    }

    @Test
    void activeHoursAndTheLongestStillSpellComeFromTheHourlySteps() {
        deviceDay(D1);
        deviceDay(D2);
        // Both days: a few steps at 7, and moving at 8, 12, 13 and 17 to 19.
        hourly(D1, 8, 12, 13, 17, 18, 19);
        hourly(D2, 8, 12, 13, 17, 18, 19);
        // D1 has no sleep that ended on it, so its day starts at the settings' 7; it ends at 23,
        // when the night that ended on D2 began. D2: up at 5:50, and in bed at 23:40.
        sleep(D2, D1.atTime(23, 0), D2.atTime(5, 50));
        sleep(D3, D2.atTime(23, 40), D3.atTime(6, 30));

        assertThat(series("activity.activeHours")).isEqualTo(Map.of(D1.toString(), 7.0, D2.toString(), 7.0));
        // D1, 7 to 23: three quiet hours at a time at most. D2, 6 to midnight: 20 to 23 is four.
        assertThat(series("activity.longestStillHours")).isEqualTo(Map.of(D1.toString(), 3.0, D2.toString(), 4.0));

        // A higher bar for an active hour: none of them reach it.
        api.patch("/api/v1/settings", user.accessToken(), Map.of("activity.activeHourSteps", 1000));
        assertThat(series("activity.activeHours")).isEqualTo(Map.of(D1.toString(), 0.0, D2.toString(), 0.0));
    }

    @Test
    void stepsCallOutANewHighButNeverANewLow() {
        deviceDay(D1, 6000);
        deviceDay(D2, 8000);
        deviceDay(D3, 3000);

        Map<String, String> flags = new java.util.TreeMap<>();
        for (JsonNode point :
                get("/api/v1/trends?metric=activity.steps" + WINDOW).get("series")) {
            flags.put(
                    point.get("date").stringValue(),
                    (point.get("newLow").booleanValue() ? "low" : "")
                            + (point.get("newHigh").booleanValue() ? "high" : ""));
        }
        // More steps is better for everyone, so D3's fewest isn't called out (FR-TRD-04).
        assertThat(flags).isEqualTo(Map.of(D1.toString(), "", D2.toString(), "high", D3.toString(), ""));
    }

    @Test
    void aGoalCanUseMeals() {
        log(food(D1, "BREAKFAST"), food(D1, "LUNCH"), food(D1, "DINNER"));
        JsonNode avg = get("/api/v1/stats?metric=meals.count&window=range:" + D1 + ".." + D1 + "&aggregation=mean");
        assertThat(avg.get("value").doubleValue()).isCloseTo(3, within(0.001));
        assertThat(avg.get("coverage").doubleValue()).isEqualTo(1);
    }

    private double stat(String metric, String aggregation) {
        return get("/api/v1/stats?metric=" + metric + WINDOW + "&aggregation=" + aggregation)
                .get("value")
                .doubleValue();
    }

    /** The metric's daily values over the window, by date. */
    private Map<String, Double> series(String metric) {
        Map<String, Double> values = new java.util.TreeMap<>();
        for (JsonNode point : get("/api/v1/trends?metric=" + metric + WINDOW).get("series")) {
            if (point.hasNonNull("value")) {
                values.put(point.get("date").stringValue(), point.get("value").doubleValue());
            }
        }
        return values;
    }

    /** The device's totals for a day. */
    private void deviceDay(LocalDate on) {
        deviceDay(on, 6000);
    }

    /** The device's totals for a day, with these steps. */
    private void deviceDay(LocalDate on, int steps) {
        WaitingValues.insertActivity(
                ownerJdbc(),
                user.id(),
                on,
                Map.of("type", "device_day", "description", "Watch", "steps", steps, "active_kcal", 300));
    }

    private void watch(LocalDate on, String type, int minutes, Double km) {
        Map<String, Object> values = new java.util.HashMap<>(
                Map.of("type", type, "description", "Watch", "duration_min", minutes, "active_kcal", 200));
        if (km != null) {
            values.put("distance_km", km);
        }
        WaitingValues.insertActivity(ownerJdbc(), user.id(), on, values);
    }

    /** Steps by hour: 800 in each active hour, 400 at 7, none otherwise. */
    private void hourly(LocalDate on, int... active) {
        List<Integer> hours = new ArrayList<>();
        for (int hour = 0; hour < 24; hour++) {
            hours.add(hour == 7 ? 400 : 0);
        }
        for (int hour : active) {
            hours.set(hour, 800);
        }
        ownerJdbc()
                .update(
                        "insert into app.steps_by_hour (id, user_id, date, hours) values (?, ?, ?, ?)",
                        UUID.randomUUID(),
                        user.id(),
                        on,
                        WaitingValues.of(hours.toString()));
    }

    private void sleep(LocalDate endedOn, java.time.LocalDateTime start, java.time.LocalDateTime end) {
        ownerJdbc()
                .update(
                        "insert into app.sleep_session (id, user_id, occurred_on, start_at, end_at, source,"
                                + " external_id) values (?, ?, ?, ?, ?, 'health_connect', ?)",
                        UUID.randomUUID(),
                        user.id(),
                        endedOn,
                        Timestamp.from(start.atZone(ZONE).toInstant()),
                        Timestamp.from(end.atZone(ZONE).toInstant()),
                        "sleep-" + endedOn);
    }

    @SafeVarargs
    private void log(Map<String, Object>... entries) {
        api.post("/api/v1/entries", user.accessToken(), Map.of("entries", List.of(entries)));
    }

    private static Map<String, Object> food(LocalDate on, String meal) {
        return Map.of(
                "kind",
                "FOOD",
                "occurredOn",
                on,
                "description",
                meal.toLowerCase(java.util.Locale.ROOT),
                "provenance",
                "ESTIMATED",
                "food",
                Map.of("mealSlot", meal, "kcal", 400, "proteinG", 20));
    }

    private static Map<String, Object> activity(LocalDate on, String type, Integer minutes, Double km) {
        Map<String, Object> fields = new HashMap<>(Map.of("type", type, "activeKcal", 300));
        if (minutes != null) {
            fields.put("durationMin", minutes);
        }
        if (km != null) {
            fields.put("distanceKm", km);
        }
        return Map.of("kind", "ACTIVITY", "occurredOn", on, "description", type, "activity", fields);
    }

    private JsonNode get(String path) {
        return api.body(api.get(path, user.accessToken()));
    }
}
