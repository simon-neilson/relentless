package app.relentless.goals;

import static app.relentless.context.support.ContextFixtures.sectionId;
import static app.relentless.context.support.ContextFixtures.write;
import static app.relentless.support.Consents.consentedUser;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** Goals on Today: progress, order, habit ticks and Today's layout (SPEC §4.18). Made-up figures. */
class GoalsIntegrationTest extends IntegrationTest {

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
                .containsExactly("energy", "budget", "macros", "metrics", "timeline");

        MvcTestResult saved = api.put(
                "/api/v1/today/layout",
                user.accessToken(),
                Map.of(
                        "cards",
                        List.of(Map.of("key", "timeline", "shown", true), Map.of("key", "metrics", "shown", false))));
        assertThat(saved).hasStatusOk();
        layout = api.body(api.get("/api/v1/today/layout", user.accessToken())).get("cards");
        assertThat(layout.findValuesAsString("key"))
                .containsExactly("timeline", "metrics", "energy", "budget", "macros");
        assertThat(layout.get(1).get("shown").booleanValue()).isFalse();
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

    /** Test users are on UTC. */
    /**
     * The user's today: the date in Sydney, their zone, with the day starting at midnight rather
     * than at the 3 AM cutoff, so it's the same whatever hour the tests run.
     */
    private String today(TestUser user) {
        api.patch("/api/v1/settings", user.accessToken(), Map.of("day.cutoffHour", 0));
        return LocalDate.now(ZoneId.of("Australia/Sydney")).toString();
    }
}
