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
    void theSameGoalConfirmedTwiceShowsOnce() {
        TestUser user = consentedUser(api);
        write(api, user, "goals_phases", "Get down to 95 kg.");
        UUID goals = sectionId(api, user, "goals_phases");
        create(user, goals, "Target weight", "weight_kg", "AT_MOST", 95, "kg", "ONGOING");
        create(user, goals, "Target weight 95kg", "weight_kg", "AT_MOST", 95, "kg", "ONGOING");

        JsonNode list = progress(user, today(user));
        assertThat(list.findValuesAsString("name")).containsExactly("Target weight");
        assertThat(list.get(0).get("sectionId").stringValue()).isEqualTo(goals.toString());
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
        JsonNode layout =
                api.body(api.get("/api/v1/today/layout", user.accessToken())).get("cards");
        assertThat(layout.findValuesAsString("key"))
                .containsExactly("budget", "coach", "energy", "macros", "metrics", "vitals", "session", "timeline");

        MvcTestResult saved = api.put(
                "/api/v1/today/layout",
                user.accessToken(),
                Map.of(
                        "cards",
                        List.of(Map.of("key", "timeline", "shown", true), Map.of("key", "metrics", "shown", false))));
        assertThat(saved).hasStatusOk();
        layout = api.body(api.get("/api/v1/today/layout", user.accessToken())).get("cards");
        assertThat(layout.findValuesAsString("key"))
                .containsExactly("timeline", "metrics", "budget", "coach", "energy", "macros", "vitals", "session");
        assertThat(layout.get(1).get("shown").booleanValue()).isFalse();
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
        return LocalDate.now(ZoneId.of(TestApi.TIMEZONE)).toString();
    }
}
