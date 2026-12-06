package app.relentless.goals;

import static app.relentless.context.support.ContextFixtures.sectionId;
import static app.relentless.context.support.ContextFixtures.write;
import static app.relentless.support.Consents.consentedUser;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.ai.AiTool;
import app.relentless.ai.ToolCall;
import app.relentless.ai.ToolResult;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/** Goals on Today: progress, order, habit ticks and Today's layout (SPEC §4.18). Made-up figures. */
class GoalsIntegrationTest extends IntegrationTest {

    @Autowired
    @Qualifier("tickHabitAiTool")
    private AiTool tickHabit;

    @Autowired
    @Qualifier("getGoalProgressAiTool")
    private AiTool getGoalProgress;

    @Autowired
    private RowLevelSecurity rowLevelSecurity;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void goalsComeInTheUsersOrderAndHabitsTickOff() {
        TestUser user = consentedUser(api);
        write(api, user, "goals_phases", "Stretch every day. Train 4 times a week. Eat 150 g protein.");
        UUID goals = sectionId(api, user, "goals_phases");
        String stretch = create(user, goals, "Stretch every day", "habit.stretch", "AT_LEAST", 1, "days", "DAILY");
        String train =
                create(user, goals, "Train 4 times a week", "training_sessions", "AT_LEAST", 4, "sessions", "WEEKLY");
        String protein = create(user, goals, "Protein", "protein_g", "AT_LEAST", 150, "g", "DAILY");
        String today = today(user);

        JsonNode list = progress(user, today);
        assertThat(list.findValuesAsString("name"))
                .containsExactly("Stretch every day", "Train 4 times a week", "Protein");
        JsonNode habit = list.get(0);
        assertThat(habit.get("kind").stringValue()).isEqualTo("HABIT");
        assertThat(habit.get("ticked").booleanValue()).isFalse();
        assertThat(habit.get("status").stringValue()).isEqualTo("TO_GO");
        assertThat(list.get(2).get("coveredBy").stringValue()).isEqualTo("macros");
        assertThat(list.get(1).get("metric").stringValue()).isEqualTo("workouts.count");

        assertThat(api.put("/api/v1/goals/" + stretch + "/ticks/" + today, user.accessToken(), Map.of()))
                .hasStatus(HttpStatus.NO_CONTENT);
        habit = progress(user, today).get(0);
        assertThat(habit.get("ticked").booleanValue()).isTrue();
        assertThat(habit.get("status").stringValue()).isEqualTo("DONE");
        assertThat(habit.get("streak").intValue()).isEqualTo(1);

        assertThat(api.delete("/api/v1/goals/" + stretch + "/ticks/" + today, user.accessToken(), null))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(progress(user, today).get(0).get("ticked").booleanValue()).isFalse();

        // Only a habit can be ticked, and not for a day still to come.
        assertThat(api.put("/api/v1/goals/" + train + "/ticks/" + today, user.accessToken(), Map.of()))
                .hasStatus(HttpStatus.BAD_REQUEST);
        String tomorrow = LocalDate.parse(today).plusDays(1).toString();
        assertThat(api.put("/api/v1/goals/" + stretch + "/ticks/" + tomorrow, user.accessToken(), Map.of()))
                .hasStatus(HttpStatus.BAD_REQUEST);

        MvcTestResult placed = api.put(
                "/api/v1/goals/order",
                user.accessToken(),
                Map.of(
                        "goals",
                        List.of(
                                Map.of("id", protein, "showOnToday", true),
                                Map.of("id", stretch, "showOnToday", false))));
        assertThat(placed).hasStatus(HttpStatus.NO_CONTENT);
        list = progress(user, today);
        assertThat(list.findValuesAsString("name"))
                .containsExactly("Protein", "Stretch every day", "Train 4 times a week");
        assertThat(list.get(1).get("showOnToday").booleanValue()).isFalse();
    }

    @Test
    void todaysLineComesWithTheGoals() {
        TestUser user = consentedUser(api);
        String today = today(user);

        // With no goals, it offers to set them (FR-GOAL-13).
        assertThat(line(user, today).get("kind").stringValue()).isEqualTo("NO_GOALS");

        write(api, user, "goals_phases", "Eat 150 g protein.");
        UUID goals = sectionId(api, user, "goals_phases");
        create(user, goals, "Protein", "protein_g", "AT_LEAST", 150, "g", "DAILY");

        JsonNode line = line(user, today);
        assertThat(line.get("kind").stringValue()).isEqualTo("ATTENTION");
        assertThat(line.get("total").intValue()).isEqualTo(1);
        JsonNode item = line.get("items").get(0);
        assertThat(item.get("name").stringValue()).isEqualTo("Protein");
        assertThat(item.get("fix").stringValue()).isEqualTo("SHORT_TODAY");
        assertThat(item.get("amount").doubleValue()).isEqualTo(150.0);
        assertThat(item.get("unit").stringValue()).isEqualTo("g");
    }

    @Test
    void aGoalOnASessionTypeIsPausedWhileTheTypeIsArchived() {
        TestUser user = consentedUser(api);
        write(api, user, "goals_phases", "Practise three times a week.");
        UUID goals = sectionId(api, user, "goals_phases");
        JsonNode added = api.body(api.post(
                "/api/v1/session-categories",
                user.accessToken(),
                Map.of("name", "Glimmering", "burnsEnergy", false, "exercise", false)));
        JsonNode category = categoryNamed(added, "Glimmering");
        JsonNode withType = api.body(api.post(
                "/api/v1/session-categories/" + category.get("id").stringValue() + "/types",
                user.accessToken(),
                Map.of("name", "Twinkle")));
        JsonNode type = categoryNamed(withType, "Glimmering").get("types").get(0);
        String metric = "sessions." + category.get("key").stringValue() + "."
                + type.get("key").stringValue() + ".count";
        create(user, goals, "Twinkle three times a week", metric, "AT_LEAST", 3, "sessions", "WEEKLY");
        String today = today(user);

        JsonNode goal = progress(user, today).get(0);
        assertThat(goal.get("metric").stringValue()).isEqualTo(metric);
        assertThat(goal.get("status").stringValue()).isNotEqualTo("PAUSED");

        assertThat(api.patch(
                        "/api/v1/session-categories/types/" + type.get("id").stringValue(),
                        user.accessToken(),
                        Map.of("archived", true)))
                .hasStatusOk();
        goal = progress(user, today).get(0);
        assertThat(goal.get("status").stringValue()).isEqualTo("PAUSED");
        assertThat(goal.get("metric").stringValue()).isEqualTo(metric);

        assertThat(api.patch(
                        "/api/v1/session-categories/types/" + type.get("id").stringValue(),
                        user.accessToken(),
                        Map.of("archived", false)))
                .hasStatusOk();
        assertThat(progress(user, today).get(0).get("status").stringValue()).isNotEqualTo("PAUSED");
    }

    private static JsonNode categoryNamed(JsonNode response, String name) {
        for (JsonNode c : response.get("categories")) {
            if (name.equals(c.get("name").stringValue())) {
                return c;
            }
        }
        throw new AssertionError("No category " + name);
    }

    @Test
    void theSameGoalAddedTwiceKeepsTheNewerOne() {
        TestUser user = consentedUser(api);
        write(api, user, "goals_phases", "Get down to 95 kg.");
        UUID goals = sectionId(api, user, "goals_phases");
        create(user, goals, "Target weight", "weight_kg", "AT_MOST", 95, "kg", "ONGOING");
        create(user, goals, "Target weight 95kg", "weight_kg", "AT_MOST", 95, "kg", "ONGOING");

        // The newer one retires the older (FR-CTX-06).
        JsonNode list = progress(user, today(user));
        assertThat(list.findValuesAsString("name")).containsExactly("Target weight 95kg");
        assertThat(list.get(0).get("sectionId").stringValue()).isEqualTo(goals.toString());
    }

    @Test
    void aGoalsPageHasTheGoalAndWhatsMovingWithItAndOnlyForItsOwner() {
        TestUser user = consentedUser(api);
        write(api, user, "goals_phases", "Get down to 95 kg.");
        String weight = create(
                user, sectionId(api, user, "goals_phases"), "Weight", "weight_kg", "AT_MOST", 95, "kg", "ONGOING");
        String today = today(user);

        JsonNode page = api.body(api.get("/api/v1/goals/" + weight + "/page?date=" + today, user.accessToken()));
        assertThat(page.get("goal").get("name").stringValue()).isEqualTo("Weight");
        // A new account has no history, so nothing has enough days to judge (FR-GOAL-17).
        assertThat(page.get("moving").isArray()).isTrue();
        assertThat(page.get("moving")).isEmpty();

        TestUser other = consentedUser(api);
        assertThat(api.get("/api/v1/goals/" + weight + "/page?date=" + today(other), other.accessToken()))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void aWeeklyGoalsChartHasAWeekForEachWeekOfTheWindowAndOnlyForItsOwner() {
        TestUser user = consentedUser(api);
        write(api, user, "goals_phases", "Train 4 times a week. Get down to 95 kg.");
        UUID goals = sectionId(api, user, "goals_phases");
        String train =
                create(user, goals, "Train 4 times a week", "training_sessions", "AT_LEAST", 4, "sessions", "WEEKLY");
        String weight = create(user, goals, "Weight", "weight_kg", "AT_MOST", 95, "kg", "ONGOING");
        String today = today(user);

        JsonNode weeks = api.body(api.get(
                        "/api/v1/goals/" + train + "/weeks?date=" + today + "&window=last:30", user.accessToken()))
                .get("weeks");
        assertThat(weeks.size()).isBetween(5, 6);
        assertThat(weeks.get(weeks.size() - 1).get("underWay").booleanValue()).isTrue();
        assertThat(weeks.get(0).get("underWay").booleanValue()).isFalse();
        assertThat(weeks.get(0).get("value").doubleValue()).isZero();

        JsonNode level = api.body(
                api.get("/api/v1/goals/" + weight + "/weeks?date=" + today + "&window=last:30", user.accessToken()));
        assertThat(level.get("weeks")).isEmpty();

        assertThat(api.get("/api/v1/goals/" + train + "/weeks?date=" + today + "&window=soon", user.accessToken()))
                .hasStatus(HttpStatus.BAD_REQUEST);
        TestUser other = consentedUser(api);
        assertThat(api.get(
                        "/api/v1/goals/" + train + "/weeks?date=" + today(other) + "&window=last:30",
                        other.accessToken()))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void anotherUsersGoalCantBeTicked() {
        TestUser owner = consentedUser(api);
        write(api, owner, "goals_phases", "Stretch every day.");
        String stretch = create(
                owner,
                sectionId(api, owner, "goals_phases"),
                "Stretch",
                "habit.stretch",
                "AT_LEAST",
                1,
                "days",
                "DAILY");
        TestUser other = consentedUser(api);
        assertThat(api.put("/api/v1/goals/" + stretch + "/ticks/" + today(other), other.accessToken(), Map.of()))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void todaysLayoutStartsWithTheDefaultsAndIsSaved() {
        TestUser user = consentedUser(api);
        JsonNode body = api.body(api.get("/api/v1/today/layout", user.accessToken()));
        assertThat(body.get("cards").findValuesAsString("key"))
                .containsExactly("recap", "budget", "coach", "energy", "macros", "metrics", "session", "timeline");
        assertThat(strings(body.get("metrics")))
                .containsExactly(
                        "measurement.weight", "measurement.waist", "activity.steps", "sleep.duration", "heart.resting");

        MvcTestResult saved = api.put(
                "/api/v1/today/layout",
                user.accessToken(),
                Map.of(
                        "cards",
                        List.of(Map.of("key", "timeline", "shown", true), Map.of("key", "metrics", "shown", false)),
                        "metrics",
                        List.of("sleep.duration", "intake.protein", "sleep.duration")));
        assertThat(saved).hasStatusOk();
        for (Object stored : ownerJdbc()
                .queryForMap("select cards, metrics from app.today_layout where user_id = ?", user.id())
                .values()) {
            assertThat(((byte[]) stored)[0]).as("encrypted").isIn((byte) 1, (byte) 2);
        }
        body = api.body(api.get("/api/v1/today/layout", user.accessToken()));
        JsonNode layout = body.get("cards");
        assertThat(layout.findValuesAsString("key"))
                .containsExactly("recap", "timeline", "metrics", "budget", "coach", "energy", "macros", "session");
        assertThat(layout.get(2).get("shown").booleanValue()).isFalse();
        assertThat(strings(body.get("metrics"))).containsExactly("sleep.duration", "intake.protein");

        // A save from an app that doesn't send tiles keeps them.
        assertThat(api.put(
                        "/api/v1/today/layout",
                        user.accessToken(),
                        Map.of("cards", List.of(Map.of("key", "metrics", "shown", true)))))
                .hasStatusOk();
        body = api.body(api.get("/api/v1/today/layout", user.accessToken()));
        assertThat(strings(body.get("metrics"))).containsExactly("sleep.duration", "intake.protein");
    }

    @Test
    void foodCardsShowOnlyWhileFoodIsLoggedUnlessTheyreSetByHand() {
        // FR-TRD-12: someone who doesn't log food sees no food cards.
        TestUser user = consentedUser(api);
        JsonNode body = api.body(api.get("/api/v1/today/layout", user.accessToken()));
        assertThat(body.get("foodInUse").booleanValue()).isFalse();
        assertThat(card(body, "budget").get("shown").booleanValue()).isFalse();
        assertThat(card(body, "budget").get("auto").booleanValue()).isTrue();
        assertThat(card(body, "energy").get("shown").booleanValue()).isFalse();
        assertThat(card(body, "macros").get("shown").booleanValue()).isFalse();
        assertThat(card(body, "metrics").get("shown").booleanValue()).isTrue();

        // Turning Macros on by hand shows it whatever the rule says; a reorder keeps the others automatic.
        assertThat(api.put(
                        "/api/v1/today/layout",
                        user.accessToken(),
                        Map.of(
                                "cards",
                                List.of(
                                        Map.of("key", "macros", "shown", true, "auto", false),
                                        Map.of("key", "budget", "shown", false, "auto", true)))))
                .hasStatusOk();
        body = api.body(api.get("/api/v1/today/layout", user.accessToken()));
        assertThat(card(body, "macros").get("shown").booleanValue()).isTrue();
        assertThat(card(body, "macros").get("auto").isNull()).isTrue();
        assertThat(card(body, "budget").get("shown").booleanValue()).isFalse();

        // Once food is logged, the automatic cards come back.
        assertThat(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "FOOD",
                                        "occurredOn",
                                        today(user),
                                        "description",
                                        "toast",
                                        "provenance",
                                        "ESTIMATED",
                                        "food",
                                        Map.of("mealSlot", "BREAKFAST", "kcal", 200, "proteinG", 6))))))
                .hasStatus(HttpStatus.CREATED);
        body = api.body(api.get("/api/v1/today/layout", user.accessToken()));
        assertThat(body.get("foodInUse").booleanValue()).isTrue();
        assertThat(card(body, "budget").get("shown").booleanValue()).isTrue();
        assertThat(card(body, "energy").get("shown").booleanValue()).isTrue();
    }

    @Test
    void aGoalOnEnergyOrAMacroShowsTheFoodCards() {
        TestUser user = consentedUser(api);
        write(api, user, "goals_phases", "Eat 150 g protein.");
        UUID goals = sectionId(api, user, "goals_phases");
        create(user, goals, "Protein", "protein_g", "AT_LEAST", 150, "g", "DAILY");
        JsonNode body = api.body(api.get("/api/v1/today/layout", user.accessToken()));
        assertThat(body.get("foodInUse").booleanValue()).isTrue();
        assertThat(card(body, "macros").get("shown").booleanValue()).isTrue();
    }

    private static JsonNode card(JsonNode layout, String key) {
        for (JsonNode card : layout.get("cards")) {
            if (card.get("key").asString().equals(key)) {
                return card;
            }
        }
        throw new AssertionError("No card " + key);
    }

    @Test
    void anOldLayoutWithTheSleepCardHiddenKeepsWeightWaistAndSteps() {
        TestUser user = consentedUser(api);
        assertThat(api.put(
                        "/api/v1/today/layout",
                        user.accessToken(),
                        Map.of("cards", List.of(Map.of("key", "vitals", "shown", false)))))
                .hasStatusOk();
        JsonNode body = api.body(api.get("/api/v1/today/layout", user.accessToken()));
        assertThat(body.get("cards").findValuesAsString("key")).doesNotContain("vitals");
        assertThat(strings(body.get("metrics")))
                .containsExactly("measurement.weight", "measurement.waist", "activity.steps");
    }

    @Test
    void tooManyTilesAreRefused() {
        TestUser user = consentedUser(api);
        List<String> tiles = java.util.stream.IntStream.range(0, 13)
                .mapToObj(i -> "measurement.m" + i)
                .toList();
        assertThat(api.put("/api/v1/today/layout", user.accessToken(), Map.of("cards", List.of(), "metrics", tiles)))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    private static List<String> strings(JsonNode array) {
        List<String> out = new java.util.ArrayList<>();
        array.forEach(n -> out.add(n.asString()));
        return out;
    }

    @Test
    void theAssistantTicksAHabitAndTheCoachReadsTheGoals() {
        TestUser user = consentedUser(api);
        write(api, user, "goals_phases", "Stretch every day. Eat 150 g protein.");
        UUID goals = sectionId(api, user, "goals_phases");
        create(user, goals, "Stretch every day", "habit.stretch", "AT_LEAST", 1, "days", "DAILY");
        create(user, goals, "Protein", "protein_g", "AT_LEAST", 150, "g", "DAILY");
        LocalDate today = LocalDate.parse(today(user));

        ToolResult ticked = run(tickHabit, user, Map.of("habit", "did my stretching", "date", "", "done", true), today);
        assertThat(ticked.error()).isFalse();
        assertThat(progress(user, today.toString()).get(0).get("ticked").booleanValue())
                .isTrue();

        ToolResult unknown = run(tickHabit, user, Map.of("habit", "meditated", "date", "", "done", true), today);
        assertThat(unknown.error()).isTrue();
        ToolResult future = run(
                tickHabit,
                user,
                Map.of("habit", "stretch", "date", today.plusDays(1).toString(), "done", true),
                today);
        assertThat(future.error()).isTrue();

        ToolResult read = run(getGoalProgress, user, Map.of("date", ""), today);
        assertThat(read.error()).isFalse();
        assertThat(read.content().toString()).contains("Stretch every day").contains("Protein");
    }

    private String create(
            TestUser user,
            UUID sectionId,
            String name,
            String metric,
            String comparator,
            int value,
            String unit,
            String cadence) {
        MvcTestResult result = api.post(
                "/api/v1/context/sections/" + sectionId + "/targets",
                user.accessToken(),
                Map.of(
                        "name", name,
                        "metric", metric,
                        "comparator", comparator,
                        "value", value,
                        "unit", unit,
                        "cadence", cadence));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result).get("id").stringValue();
    }

    private JsonNode line(TestUser user, String date) {
        MvcTestResult result = api.get("/api/v1/goals?date=" + date, user.accessToken());
        assertThat(result).hasStatusOk();
        return api.body(result).get("line");
    }

    private JsonNode progress(TestUser user, String date) {
        MvcTestResult result = api.get("/api/v1/goals?date=" + date, user.accessToken());
        assertThat(result).hasStatusOk();
        return api.body(result).get("goals");
    }

    private ToolResult run(AiTool tool, TestUser user, Map<String, Object> input, LocalDate day) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(user.id());
            return tool.run(new ToolCall(
                    user.id(),
                    UUID.randomUUID(),
                    "assistant",
                    "toolu_test",
                    json.valueToTree(input),
                    day,
                    ZoneId.of(TestApi.TIMEZONE),
                    null,
                    false));
        });
    }

    /** Test users are on Sydney time. */
    private static String today(TestUser user) {
        // The log day, as the server works it out: before the day's cut-off hour it's still yesterday.
        return app.relentless.engine.DayRules.today(java.time.Instant.now(), ZoneId.of(TestApi.TIMEZONE), 3)
                .toString();
    }
}
