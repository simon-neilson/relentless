package app.relentless.backfill;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** Backfilled estimates, end to end: found, previewed, saved as ordinary entries, undone (FR-BACK-08). */
class BackfillIntegrationTest extends IntegrationTest {

    private static final ZoneId SYDNEY = ZoneId.of("Australia/Sydney");

    @Test
    void aGapBetweenWeighInsIsEstimatedSavedAsReconstructedEntriesAndCanBeUndone() {
        TestUser user = Consents.consentedUser(api);
        api.patch("/api/v1/settings", user.accessToken(), Map.of("bmr.startKcal", 2000));
        LocalDate today = LocalDate.now(SYDNEY);
        List<Map<String, Object>> entries = new ArrayList<>();
        for (int back = 20; back >= 9; back--) {
            entries.add(food(today.minusDays(back)));
        }
        for (int back = 3; back >= 1; back--) {
            entries.add(food(today.minusDays(back)));
        }
        entries.add(weight(today.minusDays(10), 100.0));
        entries.add(weight(today.minusDays(9), 99.9));
        entries.add(weight(today.minusDays(3), 99.4));
        entries.add(weight(today.minusDays(2), 99.3));
        // The watch recorded a walk on one day of the gap.
        entries.add(Map.of(
                "kind",
                "ACTIVITY",
                "occurredOn",
                today.minusDays(6).toString(),
                "description",
                "Walk",
                "activity",
                Map.of("type", "walk", "activeKcal", 500, "steps", 12000)));
        assertThat(api.post("/api/v1/entries", user.accessToken(), Map.of("entries", entries)))
                .hasStatus(HttpStatus.CREATED);
        startedOn(user, today.minusDays(25));

        JsonNode gaps =
                api.body(api.get("/api/v1/estimates/gaps", user.accessToken())).get("gaps");

        assertThat(gaps).hasSize(1);
        JsonNode gap = gaps.get(0);
        LocalDate from = today.minusDays(8);
        LocalDate to = today.minusDays(4);
        assertThat(gap.get("from").stringValue()).isEqualTo(from.toString());
        assertThat(gap.get("to").stringValue()).isEqualTo(to.toString());
        assertThat(gap.get("weighIns").intValue()).isEqualTo(4);
        assertThat(gap.get("balance").intValue()).isNegative();
        assertThat(gap.get("days")).hasSize(5);
        JsonNode walkDay = gap.get("days").get(2);
        assertThat(walkDay.get("activityBasis").stringValue()).isEqualTo("RECORDED");
        assertThat(walkDay.get("activeKcal").intValue()).isEqualTo(500);
        assertThat(walkDay.get("food").get("kcal").intValue()).isPositive();
        assertThat(walkDay.get("working").get(0).stringValue()).startsWith("Weight fell");

        JsonNode saved = api.body(api.post(
                "/api/v1/estimates", user.accessToken(), Map.of("from", from.toString(), "to", to.toString())));

        assertThat(saved.get("entries")).hasSize(5);
        JsonNode entry = saved.get("entries").get(0);
        assertThat(entry.get("source").stringValue()).isEqualTo("ESTIMATE");
        assertThat(entry.get("provenance").stringValue()).isEqualTo("RECONSTRUCTED");
        assertThat(entry.get("description").stringValue()).isEqualTo("Backfilled estimate");
        assertThat(entry.get("assumptions").size()).isGreaterThanOrEqualTo(4);
        assertThat(api.body(api.get("/api/v1/days/" + from, user.accessToken()))
                        .get("status")
                        .stringValue())
                .isEqualTo("RECONSTRUCTED");
        assertThat(api.body(api.get("/api/v1/estimates/gaps", user.accessToken()))
                        .get("gaps"))
                .isEmpty();
        assertThat(api.post(
                        "/api/v1/estimates", user.accessToken(), Map.of("from", from.toString(), "to", to.toString())))
                .hasStatus(HttpStatus.CONFLICT);

        // Undo puts the gap back.
        api.post("/api/v1/changesets/" + saved.get("changesetId").stringValue() + "/undo", user.accessToken(), null);
        assertThat(api.body(api.get("/api/v1/estimates/gaps", user.accessToken()))
                        .get("gaps"))
                .hasSize(1);
    }

    @Test
    void backfillHistoryFindsGapsBeforeFirstUseWithDistantWeighInsAndSavesThemAsOneChange() {
        TestUser user = Consents.consentedUser(api);
        api.patch("/api/v1/settings", user.accessToken(), Map.of("bmr.startKcal", 2000));
        LocalDate today = LocalDate.now(SYDNEY);
        List<Map<String, Object>> entries = new ArrayList<>();
        for (int back = 45; back >= 31; back--) {
            entries.add(food(today.minusDays(back)));
        }
        for (int back = 10; back >= 1; back--) {
            entries.add(food(today.minusDays(back)));
        }
        // Weighed only now and then, as an old spreadsheet might be.
        entries.add(weight(today.minusDays(40), 101.0));
        entries.add(weight(today.minusDays(5), 99.0));
        assertThat(api.post("/api/v1/entries", user.accessToken(), Map.of("entries", entries)))
                .hasStatus(HttpStatus.CREATED);
        startedOn(user, today.minusDays(3));

        assertThat(api.body(api.get("/api/v1/estimates/gaps", user.accessToken()))
                        .get("gaps"))
                .as("the Log's prompt keeps to days since first use")
                .isEmpty();

        JsonNode history = api.body(api.get("/api/v1/estimates/history", user.accessToken()));

        assertThat(history.get("gaps")).hasSize(1);
        JsonNode gap = history.get("gaps").get(0);
        assertThat(gap.get("from").stringValue()).isEqualTo(today.minusDays(30).toString());
        assertThat(gap.get("to").stringValue()).isEqualTo(today.minusDays(11).toString());
        assertThat(gap.get("weighIns").intValue()).isEqualTo(2);
        assertThat(gap.get("balance").intValue()).isNegative();
        assertThat(history.get("days").intValue()).isEqualTo(20);
        assertThat(history.get("estimatedKcal").intValue()).isPositive();
        assertThat(api.body(api.get("/api/v1/estimates/history", user.accessToken())))
                .as("a dry run saves nothing")
                .isEqualTo(history);

        JsonNode saved = api.body(saveHistory(user, "history-1"));

        assertThat(saved.get("entries").size()).isGreaterThanOrEqualTo(20);
        assertThat(saved.get("entries").get(0).get("provenance").stringValue()).isEqualTo("RECONSTRUCTED");
        JsonNode again = api.body(saveHistory(user, "history-1"));
        assertThat(again.get("changesetId")).isEqualTo(saved.get("changesetId"));
        assertThat(api.body(api.get("/api/v1/estimates/history", user.accessToken()))
                        .get("gaps"))
                .isEmpty();
        assertThat(api.post("/api/v1/estimates/history", user.accessToken(), null))
                .hasStatus(HttpStatus.CONFLICT);

        // One undo takes the whole history back out.
        api.post("/api/v1/changesets/" + saved.get("changesetId").stringValue() + "/undo", user.accessToken(), null);
        assertThat(api.body(api.get("/api/v1/estimates/history", user.accessToken()))
                        .get("gaps"))
                .hasSize(1);
    }

    @Test
    void aGapDayTheDeviceHasIsntGivenTheUsualActivityWhateverSourceCounts() {
        TestUser user = Consents.consentedUser(api);
        // Only logged activity counts, and the gap's days have just the watch's.
        api.patch(
                "/api/v1/settings",
                user.accessToken(),
                Map.of("bmr.startKcal", 2000, "activity.activeKcalSource", "logged"));
        LocalDate today = LocalDate.now(SYDNEY);
        List<Map<String, Object>> entries = new ArrayList<>();
        for (int back = 45; back >= 31; back--) {
            entries.add(food(today.minusDays(back)));
        }
        for (int back = 10; back >= 1; back--) {
            entries.add(food(today.minusDays(back)));
        }
        entries.add(weight(today.minusDays(40), 101.0));
        entries.add(weight(today.minusDays(5), 99.0));
        assertThat(api.post("/api/v1/entries", user.accessToken(), Map.of("entries", entries)))
                .hasStatus(HttpStatus.CREATED);
        // The watch and phone had every day, the gap's too.
        for (int back = 45; back >= 1; back--) {
            ownerJdbc()
                    .update(
                            "insert into app.activity_entry (id, user_id, occurred_on, type, description, steps,"
                                    + " active_kcal, source, provenance, confidence) values (?, ?, ?, 'device_day',"
                                    + " 'Watch', 6000, 30, 'HEALTH_CONNECT', 'PRECISE', 1)",
                            java.util.UUID.randomUUID(),
                            user.id(),
                            today.minusDays(back));
        }

        JsonNode history = api.body(api.get("/api/v1/estimates/history", user.accessToken()));

        assertThat(history.get("gaps")).isNotEmpty();
        for (JsonNode day : history.get("gaps").get(0).get("days")) {
            assertThat(day.get("activityBasis").stringValue())
                    .as(day.get("date").stringValue())
                    .isEqualTo("RECORDED");
            assertThat(day.get("activity").isNull()).isTrue();
        }
    }

    @Test
    void aGapDayGetsEverydayMovementOnlyAndTheEstimateIsNoSession() {
        // FR-BACK-08, FR-TRN-45. Made-up figures: someone who trains four days a week, with a walk
        // every day, then a gap.
        TestUser user = Consents.consentedUser(api);
        api.patch("/api/v1/settings", user.accessToken(), Map.of("bmr.startKcal", 2000));
        LocalDate today = LocalDate.now(SYDNEY);
        List<Map<String, Object>> entries = new ArrayList<>();
        for (int back = 36; back >= 9; back--) {
            LocalDate day = today.minusDays(back);
            entries.add(food(day));
            entries.add(activity(day, "Walk", "walk", 300, 30));
            if (back % 7 < 4) {
                entries.add(activity(day, "Strength session", "strength", 500, 60));
            }
        }
        for (int back = 3; back >= 1; back--) {
            entries.add(food(today.minusDays(back)));
        }
        entries.add(weight(today.minusDays(10), 100.0));
        entries.add(weight(today.minusDays(9), 99.9));
        entries.add(weight(today.minusDays(3), 99.4));
        entries.add(weight(today.minusDays(2), 99.3));
        assertThat(api.post("/api/v1/entries", user.accessToken(), Map.of("entries", entries)))
                .hasStatus(HttpStatus.CREATED);
        startedOn(user, today.minusDays(40));
        LocalDate from = today.minusDays(8);
        LocalDate to = today.minusDays(4);

        JsonNode gap = api.body(api.get("/api/v1/estimates/gaps", user.accessToken()))
                .get("gaps")
                .get(0);

        // Every gap day gets the walk's 300 kcal, never a share of the sessions' 500.
        assertThat(gap.get("from").stringValue()).isEqualTo(from.toString());
        for (JsonNode day : gap.get("days")) {
            assertThat(day.get("activityBasis").stringValue()).isEqualTo("TYPICAL");
            assertThat(day.get("activity").get("activeKcal").intValue()).isEqualTo(300);
            assertThat(day.get("activityWorking").get(0).stringValue()).contains("workouts left out");
        }

        api.post("/api/v1/estimates", user.accessToken(), Map.of("from", from.toString(), "to", to.toString()));

        // The saved estimate is no session: no workout, gym day or active minutes on the gap's days.
        String window = "&window=range:" + from + ".." + to + "&aggregation=sum";
        for (String metric : List.of("workouts.count", "gym.days", "activity.activeMinutes")) {
            JsonNode sum = api.body(api.get("/api/v1/stats?metric=" + metric + window, user.accessToken()));
            assertThat(sum.get("value").isNull() || sum.get("value").doubleValue() == 0)
                    .as(metric)
                    .isTrue();
        }
    }

    private static Map<String, Object> activity(LocalDate day, String description, String type, int kcal, int minutes) {
        return Map.of(
                "kind",
                "ACTIVITY",
                "occurredOn",
                day.toString(),
                "description",
                description,
                "activity",
                Map.of("type", type, "activeKcal", kcal, "durationMin", minutes));
    }

    private MvcTestResult saveHistory(TestUser user, String key) {
        return mvc.post()
                .uri("/api/v1/estimates/history")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken())
                .header("Idempotency-Key", key)
                .exchange();
    }

    private static Map<String, Object> food(LocalDate day) {
        return Map.of(
                "kind",
                "FOOD",
                "occurredOn",
                day.toString(),
                "description",
                "Usual day",
                "food",
                Map.of("kcal", 1940, "proteinG", 150, "carbsG", 200, "fatG", 60));
    }

    private static Map<String, Object> weight(LocalDate day, double kg) {
        return Map.of(
                "kind",
                "MEASUREMENT",
                "occurredOn",
                day.toString(),
                "measurement",
                Map.of("typeKey", "weight", "value", kg));
    }

    /** Makes the user's entries look as if they were recorded on {@code day}, so it's their first use. */
    private static void startedOn(TestUser user, LocalDate day) {
        Timestamp at = Timestamp.from(day.atTime(LocalTime.NOON).atZone(SYDNEY).toInstant());
        for (String table : List.of("food_entry", "activity_entry", "measurement")) {
            ownerJdbc().update("update app." + table + " set created_at = ? where user_id = ?", at, user.id());
        }
    }
}
