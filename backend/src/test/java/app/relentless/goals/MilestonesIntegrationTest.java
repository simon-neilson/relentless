package app.relentless.goals;

import static app.relentless.context.support.ContextFixtures.sectionId;
import static app.relentless.context.support.ContextFixtures.write;
import static app.relentless.support.Consents.consentedUser;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** Milestones on the way to a long goal (FR-GOAL-18 to FR-GOAL-23). Made-up figures. */
class MilestonesIntegrationTest extends IntegrationTest {

    @Test
    void aLongWeightGoalIsPlannedSavedJudgedByTheNextMilestoneAndCleared() {
        TestUser user = consentedUser(api);
        LocalDate today = today();
        // Weigh-ins every other day over 8 weeks, coming down from 106 to about 102.
        weighIns(user, today, 56, 106.0, -0.07);
        write(api, user, "goals_phases", "Get my weight down to 95 kg over the next six months.");
        UUID section = sectionId(api, user, "goals_phases");
        String id = create(user, section, "weight_kg", "AT_MOST", 95, "BY_DATE", today.plusWeeks(26));

        JsonNode goal = goal(user, today, id);
        assertThat(goal.get("canBreakDown").booleanValue()).isTrue();
        assertThat(goal.get("milestones").isNull()).isTrue();

        JsonNode plan = api.body(ok(
                api.post("/api/v1/goals/milestones/plan", user.accessToken(), Map.of("goalId", id, "everyWeeks", 4))));
        assertThat(plan.get("problem").isNull()).isTrue();
        JsonNode points = plan.get("milestones");
        assertThat(points.size()).isBetween(6, 7);
        assertThat(points.get(points.size() - 1).get("value").doubleValue()).isEqualTo(95.0);
        assertThat(points.get(0).get("value").doubleValue())
                .isLessThan(plan.get("start").doubleValue())
                .isGreaterThan(95.0);

        List<Map<String, Object>> keep = new ArrayList<>();
        for (int i = 0; i < points.size() - 1; i++) {
            keep.add(Map.of(
                    "value", points.get(i).get("value").doubleValue(),
                    "due", points.get(i).get("due").stringValue()));
        }
        JsonNode saved = api.body(
                ok(api.put("/api/v1/goals/" + id + "/milestones", user.accessToken(), Map.of("milestones", keep))));
        JsonNode after = find(saved.get("goals"), id);
        JsonNode milestones = after.get("milestones");
        assertThat(milestones.get("count").intValue()).isEqualTo(points.size());
        assertThat(milestones.get("next").intValue()).isEqualTo(1);
        assertThat(milestones.get("items").get(0).get("state").stringValue()).isEqualTo("NEXT");
        assertThat(milestones.get("items").get(points.size() - 1).get("last").booleanValue())
                .isTrue();
        assertThat(after.get("canBreakDown").booleanValue()).isFalse();

        // Out of order is refused.
        List<Map<String, Object>> backwards = new ArrayList<>(keep);
        java.util.Collections.reverse(backwards);
        assertThat(api.put("/api/v1/goals/" + id + "/milestones", user.accessToken(), Map.of("milestones", backwards)))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(api.delete("/api/v1/goals/" + id + "/milestones", user.accessToken(), null))
                .hasStatus(HttpStatus.NO_CONTENT);
        JsonNode cleared = goal(user, today, id);
        assertThat(cleared.get("milestones").isNull()).isTrue();
        assertThat(cleared.get("canBreakDown").booleanValue()).isTrue();

        JsonNode versions = api.body(ok(api.get("/api/v1/context/targets/" + id + "/versions", user.accessToken())));
        assertThat(versions.toString()).contains("\"version\":3");
    }

    @Test
    void anOngoingGoalIsOfferedPacesAndTakesADateWhenBrokenDown() {
        TestUser user = consentedUser(api);
        LocalDate today = today();
        weighIns(user, today, 56, 106.0, -0.07);
        write(api, user, "goals_phases", "Get my weight down to 95 kg.");
        UUID section = sectionId(api, user, "goals_phases");
        String id = create(user, section, "weight_kg", "AT_MOST", 95, "ONGOING", null);

        assertThat(goal(user, today, id).get("canBreakDown").booleanValue()).isTrue();
        JsonNode plan =
                api.body(ok(api.post("/api/v1/goals/milestones/plan", user.accessToken(), Map.of("goalId", id))));
        assertThat(plan.get("milestones").size()).isZero();
        assertThat(plan.get("paces").size()).isBetween(2, 3);
        String due = plan.get("paces").get(0).get("due").stringValue();

        JsonNode dated = api.body(
                ok(api.post("/api/v1/goals/milestones/plan", user.accessToken(), Map.of("goalId", id, "due", due))));
        List<Map<String, Object>> keep = new ArrayList<>();
        JsonNode points = dated.get("milestones");
        for (int i = 0; i < points.size() - 1; i++) {
            keep.add(Map.of(
                    "value", points.get(i).get("value").doubleValue(),
                    "due", points.get(i).get("due").stringValue()));
        }
        JsonNode saved = api.body(ok(api.put(
                "/api/v1/goals/" + id + "/milestones", user.accessToken(), Map.of("milestones", keep, "due", due))));
        JsonNode after = find(saved.get("goals"), id);
        assertThat(after.get("cadence").stringValue()).isEqualTo("BY_DATE");
        assertThat(after.get("due").stringValue()).isEqualTo(due);
        assertThat(after.get("milestones").get("count").intValue()).isEqualTo(points.size());
    }

    @Test
    void aDraftGoalCanBePlannedButADailyGoalCannot() {
        TestUser user = consentedUser(api);
        LocalDate today = today();
        weighIns(user, today, 56, 106.0, -0.07);
        Map<String, Object> draft = new HashMap<>(Map.of(
                "metric",
                "weight_kg",
                "comparator",
                "AT_MOST",
                "target",
                95,
                "due",
                today.plusWeeks(20).toString()));
        JsonNode plan = api.body(ok(api.post("/api/v1/goals/milestones/plan", user.accessToken(), draft)));
        assertThat(plan.get("milestones").size()).isEqualTo(5);

        draft.put("metric", "protein_g");
        JsonNode refused = api.body(ok(api.post("/api/v1/goals/milestones/plan", user.accessToken(), draft)));
        assertThat(refused.get("problem").stringValue()).contains("level");
        assertThat(refused.get("milestones").size()).isZero();
    }

    private void weighIns(TestUser user, LocalDate today, int days, double first, double perDay) {
        List<Map<String, Object>> entries = new ArrayList<>();
        for (int d = days; d >= 0; d -= 2) {
            double kg = Math.round((first + perDay * (days - d)) * 10.0) / 10.0;
            entries.add(Map.of(
                    "kind", "MEASUREMENT",
                    "occurredOn", today.minusDays(d).toString(),
                    "measurement", Map.of("typeKey", "weight", "value", kg, "unit", "kg")));
        }
        assertThat(api.post("/api/v1/entries", user.accessToken(), Map.of("entries", entries)))
                .hasStatus(HttpStatus.CREATED);
    }

    private String create(
            TestUser user, UUID section, String metric, String comparator, int value, String cadence, LocalDate to) {
        Map<String, Object> body = new HashMap<>(Map.of(
                "name", "Weight",
                "metric", metric,
                "comparator", comparator,
                "value", value,
                "unit", "kg",
                "cadence", cadence));
        if (to != null) {
            body.put("validTo", to.toString());
        }
        MvcTestResult result = api.post("/api/v1/context/sections/" + section + "/targets", user.accessToken(), body);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result).get("id").stringValue();
    }

    private JsonNode goal(TestUser user, LocalDate date, String id) {
        return find(
                api.body(ok(api.get("/api/v1/goals?date=" + date, user.accessToken())))
                        .get("goals"),
                id);
    }

    private static JsonNode find(JsonNode goals, String id) {
        for (JsonNode g : goals) {
            if (g.get("id").stringValue().equals(id)) {
                return g;
            }
        }
        throw new AssertionError("No goal " + id + " in " + goals);
    }

    private static MvcTestResult ok(MvcTestResult result) {
        assertThat(result).hasStatusOk();
        return result;
    }

    /** Test users are on Sydney time; before the day's cut-off hour it's still yesterday. */
    private static LocalDate today() {
        return app.relentless.engine.DayRules.today(java.time.Instant.now(), ZoneId.of(TestApi.TIMEZONE), 3);
    }
}
