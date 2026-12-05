package app.relentless.goals;

import static app.relentless.context.support.ContextFixtures.sectionId;
import static app.relentless.context.support.ContextFixtures.write;
import static app.relentless.support.Consents.consentedUser;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.time.Instant;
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
    void editingAGoalsTargetPlansItsMilestonesAgainAndItsNameFollows() {
        TestUser user = consentedUser(api);
        LocalDate today = today();
        weighIns(user, today, 56, 106.0, -0.07);
        write(api, user, "goals_phases", "Get my weight down to 95 kg over the next six months.");
        UUID section = sectionId(api, user, "goals_phases");
        String id = create(user, section, "weight_kg", "AT_MOST", 95, "BY_DATE", today.plusWeeks(26));
        ok(api.patch(
                "/api/v1/context/targets/" + id,
                user.accessToken(),
                Map.of("expectedVersion", 1, "name", "Target weight 95kg")));
        JsonNode plan = api.body(ok(
                api.post("/api/v1/goals/milestones/plan", user.accessToken(), Map.of("goalId", id, "everyWeeks", 4))));
        JsonNode points = plan.get("milestones");
        List<Map<String, Object>> keep = new ArrayList<>();
        for (int i = 0; i < points.size() - 1; i++) {
            keep.add(Map.of(
                    "value", points.get(i).get("value").doubleValue(),
                    "due", points.get(i).get("due").stringValue()));
        }
        ok(api.put("/api/v1/goals/" + id + "/milestones", user.accessToken(), Map.of("milestones", keep)));
        JsonNode before = goal(user, today, id).get("milestones").get("items");
        int version = api.body(ok(api.get("/api/v1/context/targets/" + id, user.accessToken())))
                .get("version")
                .intValue();

        // The target moves from 95 to 97 kg: the name says so, and the milestones lead to it.
        JsonNode edited = api.body(ok(api.patch(
                "/api/v1/context/targets/" + id,
                user.accessToken(),
                Map.of("expectedVersion", version, "name", "Target weight 95kg", "value", 97))));
        assertThat(edited.get("name").stringValue()).isEqualTo("Target weight 97kg");
        // The answer is the goal as it now stands, so the next edit's version holds.
        JsonNode stored = api.body(ok(api.get("/api/v1/context/targets/" + id, user.accessToken())));
        assertThat(edited.get("version").intValue())
                .isEqualTo(stored.get("version").intValue());
        JsonNode after = goal(user, today, id).get("milestones").get("items");
        assertThat(after.get(after.size() - 1).get("value").doubleValue()).isEqualTo(97.0);
        assertThat(after.get(0).get("value").doubleValue())
                .isNotEqualTo(before.get(0).get("value").doubleValue())
                .isGreaterThan(97.0);

        // Made ongoing, it has no date for milestones, so they go.
        ok(api.patch(
                "/api/v1/context/targets/" + id,
                user.accessToken(),
                Map.of("expectedVersion", stored.get("version").intValue(), "cadence", "ONGOING")));
        assertThat(goal(user, today, id).get("milestones").isNull()).isTrue();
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

    @Test
    void aReachedGoalIsKeptAsOngoingOrRaisedToANewTarget() {
        TestUser user = consentedUser(api);
        LocalDate today = today();
        weighIns(user, today, 56, 106.0, -0.2);
        write(api, user, "goals_phases", "Get my weight under 99 kg.");
        UUID section = sectionId(api, user, "goals_phases");
        String id = create(user, section, "weight_kg", "AT_MOST", 99, "BY_DATE", today.plusWeeks(10));
        started(user, id, today.minusDays(50));

        JsonNode reached = goal(user, today, id);
        assertThat(reached.get("status").stringValue()).isEqualTo("DONE");
        assertThat(strings(reached.get("actions"))).containsExactly("KEEP", "RAISE", "RETIRE");

        JsonNode raised = find(
                answer(
                        user,
                        id,
                        Map.of(
                                "action",
                                "RAISE",
                                "target",
                                92,
                                "due",
                                today.plusWeeks(16).toString())),
                id);
        assertThat(raised.get("target").doubleValue()).isEqualTo(92.0);
        assertThat(raised.get("due").stringValue())
                .isEqualTo(today.plusWeeks(16).toString());
        assertThat(raised.get("canBreakDown").booleanValue()).isTrue();
        assertThat(strings(raised.get("actions"))).isEmpty();

        String other = create(user, section, "weight_kg", "AT_MOST", 100, "BY_DATE", today.plusWeeks(10));
        started(user, other, today.minusDays(50));
        JsonNode kept = find(answer(user, other, Map.of("action", "KEEP")), other);
        assertThat(kept.get("cadence").stringValue()).isEqualTo("ONGOING");
        assertThat(kept.get("due").isNull()).isTrue();
        assertThat(strings(kept.get("actions"))).isEmpty();
    }

    @Test
    void aGoalWhoseDatePassedMovesItsDateOrRetiresAndComesBack() {
        TestUser user = consentedUser(api);
        LocalDate today = today();
        weighIns(user, today, 56, 106.0, -0.07);
        write(api, user, "goals_phases", "Get my weight down to 90 kg.");
        UUID section = sectionId(api, user, "goals_phases");
        String id = create(user, section, "weight_kg", "AT_MOST", 90, "BY_DATE", today.minusDays(3));

        assertThat(strings(goal(user, today, id).get("actions"))).containsExactly("MOVE_DATE", "KEEP_GOING", "RETIRE");
        String due = today.plusWeeks(30).toString();
        JsonNode moved = find(answer(user, id, Map.of("action", "MOVE_DATE", "due", due)), id);
        assertThat(moved.get("due").stringValue()).isEqualTo(due);
        assertThat(strings(moved.get("actions"))).isEmpty();

        JsonNode afterRetire = answer(user, id, Map.of("action", "RETIRE"));
        assertThat(afterRetire.findValuesAsString("id")).doesNotContain(id);
        JsonNode back = answer(user, id, Map.of("action", "REACTIVATE"));
        assertThat(back.findValuesAsString("id")).contains(id);
    }

    @Test
    void aPausedGoalIsNotJudgedAndResumingCanMoveItsDateAndOpenMilestonesBack() {
        TestUser user = consentedUser(api);
        LocalDate today = today();
        weighIns(user, today, 56, 106.0, -0.07);
        write(api, user, "goals_phases", "Get my weight down to 95 kg.");
        UUID section = sectionId(api, user, "goals_phases");
        LocalDate due = today.plusWeeks(20);
        String id = create(user, section, "weight_kg", "AT_MOST", 95, "BY_DATE", due);
        ok(api.put(
                "/api/v1/goals/" + id + "/milestones",
                user.accessToken(),
                Map.of(
                        "milestones",
                        List.of(Map.of("value", 99.0, "due", today.plusWeeks(8).toString())))));

        JsonNode paused = find(answer(user, id, Map.of("action", "PAUSE")), id);
        assertThat(paused.get("status").stringValue()).isEqualTo("PAUSED");
        assertThat(paused.get("pausedOn").stringValue()).isEqualTo(today.toString());
        assertThat(strings(paused.get("actions"))).isEmpty();

        // Paused today, so there's nothing to move back: the dates hold.
        JsonNode resumed = find(answer(user, id, Map.of("action", "RESUME", "shift", true)), id);
        assertThat(resumed.get("status").stringValue()).isNotEqualTo("PAUSED");
        assertThat(resumed.get("pausedOn").isNull()).isTrue();
        assertThat(resumed.get("due").stringValue()).isEqualTo(due.toString());

        assertThat(api.post("/api/v1/goals/" + id + "/lifecycle", user.accessToken(), Map.of("action", "RESUME")))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aRetiredGoalIsListedUnderPastGoalsOnlyForItsOwner() {
        TestUser user = consentedUser(api);
        LocalDate today = today();
        weighIns(user, today, 56, 106.0, -0.07);
        write(api, user, "goals_phases", "Get my weight down to 90 kg.");
        UUID section = sectionId(api, user, "goals_phases");
        String id = create(user, section, "weight_kg", "AT_MOST", 90, "BY_DATE", today.plusWeeks(20));

        assertThat(api.body(ok(api.get("/api/v1/goals/past", user.accessToken())))
                        .get("goals"))
                .isEmpty();
        answer(user, id, Map.of("action", "RETIRE"));

        JsonNode past =
                api.body(ok(api.get("/api/v1/goals/past", user.accessToken()))).get("goals");
        assertThat(past).hasSize(1);
        assertThat(past.get(0).get("goal").get("id").stringValue()).isEqualTo(id);
        assertThat(past.get(0).get("retiredOn").stringValue()).isEqualTo(today.toString());

        TestUser other = consentedUser(api);
        assertThat(api.body(ok(api.get("/api/v1/goals/past", other.accessToken())))
                        .get("goals"))
                .isEmpty();
    }

    @Test
    void toCheckListsAGoalWhoseDatePassedUntilItIsAnswered() {
        TestUser user = consentedUser(api);
        LocalDate today = today();
        assertThat(checks(user, today)).isEmpty();
        weighIns(user, today, 56, 106.0, -0.07);
        write(api, user, "goals_phases", "Get my weight down to 90 kg.");
        UUID section = sectionId(api, user, "goals_phases");
        String id = create(user, section, "weight_kg", "AT_MOST", 90, "BY_DATE", today.minusDays(3));

        JsonNode items = checks(user, today);
        assertThat(items).hasSize(1);
        assertThat(items.get(0).get("kind").stringValue()).isEqualTo("GOAL_DATE_PASSED");
        assertThat(items.get(0).get("since").stringValue())
                .isEqualTo(today.minusDays(2).toString());
        assertThat(items.get(0).get("goal").get("id").stringValue()).isEqualTo(id);
        assertThat(strings(items.get(0).get("actions"))).containsExactly("MOVE_DATE", "KEEP_GOING", "RETIRE");

        answer(user, id, Map.of("action", "KEEP_GOING"));
        assertThat(checks(user, today)).isEmpty();

        TestUser other = consentedUser(api);
        assertThat(checks(other, today)).isEmpty();
    }

    @Test
    void aGoalRetiredBeforeTheDayEndsIsDatedTheDayBefore() {
        // 1:30 AM: the person's day hasn't ended, so the goal was retired yesterday (SPEC §5.1).
        Instant smallHours = nextSmallHours();
        clock.pin(smallHours);
        LocalDate calendarDate = smallHours.atZone(ZoneId.of(TestApi.TIMEZONE)).toLocalDate();
        TestUser user = consentedUser(api);
        LocalDate today = today();
        assertThat(today).isEqualTo(calendarDate.minusDays(1));
        weighIns(user, today, 56, 106.0, -0.07);
        write(api, user, "goals_phases", "Get my weight down to 90 kg.");
        UUID section = sectionId(api, user, "goals_phases");
        String id = create(user, section, "weight_kg", "AT_MOST", 90, "BY_DATE", today.plusWeeks(20));
        answer(user, id, Map.of("action", "RETIRE"));
        // The database dates the change by the real clock: put it at 1:30 AM.
        ownerJdbc()
                .update(
                        "update app.derived_target set updated_at = ? where id = ?::uuid",
                        java.sql.Timestamp.from(smallHours),
                        id);

        JsonNode past =
                api.body(ok(api.get("/api/v1/goals/past", user.accessToken()))).get("goals");
        assertThat(past.get(0).get("retiredOn").stringValue()).isEqualTo(today.toString());
    }

    private JsonNode checks(TestUser user, LocalDate date) {
        return api.body(ok(api.get("/api/v1/today/checks?date=" + date, user.accessToken())))
                .get("items");
    }

    @Test
    void aPassedByMilestoneIsOfferedARePlanThatKeepsItAsItWas() {
        TestUser user = consentedUser(api);
        LocalDate today = today();
        weighIns(user, today, 56, 106.0, -0.07);
        write(api, user, "goals_phases", "Get my weight down to 95 kg.");
        UUID section = sectionId(api, user, "goals_phases");
        String id = create(user, section, "weight_kg", "AT_MOST", 95, "BY_DATE", today.plusWeeks(20));
        List<Map<String, Object>> milestones = List.of(
                Map.of("value", 100.0, "due", today.minusDays(5).toString()),
                Map.of("value", 99.0, "due", today.plusWeeks(6).toString()),
                Map.of("value", 97.0, "due", today.plusWeeks(12).toString()));
        ok(api.put("/api/v1/goals/" + id + "/milestones", user.accessToken(), Map.of("milestones", milestones)));

        JsonNode before = goal(user, today, id);
        assertThat(before.get("milestones").get("items").get(0).get("state").stringValue())
                .isEqualTo("PASSED");
        assertThat(strings(before.get("actions"))).containsExactly("REPLAN");

        JsonNode after = find(answer(user, id, Map.of("action", "REPLAN")), id);
        JsonNode items = after.get("milestones").get("items");
        assertThat(items.get(0).get("value").doubleValue()).isEqualTo(100.0);
        assertThat(items.get(0).get("state").stringValue()).isEqualTo("PASSED");
        // The open ones now step down from today's figure, about 102, so the next is higher than before.
        assertThat(items.get(1).get("value").doubleValue()).isGreaterThan(99.0);
        assertThat(items.get(2).get("value").doubleValue())
                .isBetween(
                        items.get(3).get("value").doubleValue(),
                        items.get(1).get("value").doubleValue());
    }

    private JsonNode answer(TestUser user, String id, Map<String, Object> body) {
        return api.body(ok(api.post("/api/v1/goals/" + id + "/lifecycle", user.accessToken(), body)))
                .get("goals");
    }

    /** Starts a goal on an earlier day, as if it had been set then. */
    private void started(TestUser user, String id, LocalDate from) {
        JsonNode target = api.body(ok(api.get("/api/v1/context/targets/" + id, user.accessToken())));
        Map<String, Object> body = new HashMap<>();
        body.put("expectedVersion", target.get("version").intValue());
        body.put(
                "validity",
                Map.of("from", from.toString(), "to", target.get("validTo").stringValue()));
        ok(api.patch("/api/v1/context/targets/" + id, user.accessToken(), body));
    }

    private static List<String> strings(JsonNode array) {
        List<String> found = new ArrayList<>();
        array.forEach(n -> found.add(n.stringValue()));
        return found;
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
}
