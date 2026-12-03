package app.relentless.recap;

import static app.relentless.context.support.ContextFixtures.sectionId;
import static app.relentless.context.support.ContextFixtures.write;
import static app.relentless.support.Consents.consentedUser;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** Your week (FR-COACH-11), through the API. Made-up figures. */
class RecapIntegrationTest extends IntegrationTest {

    @Test
    void anEmptyWeekHasNoStoryAndOffersGoals() {
        TestUser user = consentedUser(api);
        JsonNode week = week(user, null);
        assertThat(week.get("ended").booleanValue()).isTrue();
        assertThat(week.get("hasStory").booleanValue()).isFalse();
        assertThat(week.get("onToday").booleanValue()).isFalse();
        assertThat(week.get("goals").size()).isZero();
        assertThat(week.get("sessions").isNull()).isTrue();
        assertThat(week.get("food").isNull()).isTrue();
        assertThat(week.get("next").get("kind").stringValue()).isEqualTo("SET_GOALS");

        MvcTestResult weeks = api.get("/api/v1/recap/weeks", user.accessToken());
        assertThat(weeks).hasStatusOk();
        assertThat(api.body(weeks).size()).isZero();
    }

    @Test
    void aHabitTickedOnMostDaysIsOnTrackForTheWeek() {
        TestUser user = consentedUser(api);
        JsonNode empty = week(user, null);
        LocalDate start = LocalDate.parse(empty.get("weekStart").stringValue());

        write(api, user, "goals_phases", "Stretch every day.");
        UUID goals = sectionId(api, user, "goals_phases");
        MvcTestResult created = api.post(
                "/api/v1/context/sections/" + goals + "/targets",
                user.accessToken(),
                Map.of(
                        "name", "Stretch every day",
                        "metric", "habit.stretch",
                        "comparator", "AT_LEAST",
                        "value", 1,
                        "unit", "days",
                        "cadence", "DAILY",
                        "validFrom", start.minusWeeks(2).toString()));
        assertThat(created).hasStatus(HttpStatus.CREATED);
        String id = api.body(created).get("id").stringValue();
        for (int i = 0; i < 5; i++) {
            assertThat(api.put("/api/v1/goals/" + id + "/ticks/" + start.plusDays(i), user.accessToken(), Map.of()))
                    .hasStatus(HttpStatus.NO_CONTENT);
        }

        JsonNode week = week(user, start.plusDays(3).toString());
        assertThat(week.get("weekStart").stringValue()).isEqualTo(start.toString());
        assertThat(week.get("hasStory").booleanValue()).isTrue();
        assertThat(week.get("goalsTotal").intValue()).isEqualTo(1);
        assertThat(week.get("goalsOnTrack").intValue()).isEqualTo(1);
        JsonNode goal = week.get("goals").get(0);
        assertThat(goal.get("figure").stringValue()).isEqualTo("DAYS_TICKED");
        assertThat(goal.get("daysMet").intValue()).isEqualTo(5);
        assertThat(goal.get("daysJudged").intValue()).isEqualTo(7);
        assertThat(goal.get("status").stringValue()).isEqualTo("ON_TRACK");
        assertThat(goal.get("days").size()).isEqualTo(7);
        assertThat(goal.get("days").get(0).get("met").booleanValue()).isTrue();
        assertThat(goal.get("days").get(6).get("met").booleanValue()).isFalse();
        // Five days in a row reached during the week.
        assertThat(week.get("moments").findValuesAsString("kind")).contains("STREAK");
        assertThat(week.get("next").get("kind").stringValue()).isEqualTo("KEEP_GOING");
    }

    @Test
    void aWeekNotStartedIsRefused() {
        TestUser user = consentedUser(api);
        String later = LocalDate.now().plusWeeks(3).toString();
        assertThat(api.get("/api/v1/recap/week?start=" + later, user.accessToken()))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    private JsonNode week(TestUser user, String start) {
        MvcTestResult result =
                api.get("/api/v1/recap/week" + (start == null ? "" : "?start=" + start), user.accessToken());
        assertThat(result).hasStatusOk();
        return api.body(result);
    }
}
