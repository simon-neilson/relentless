package app.relentless.coach.prompt;

import static app.relentless.coach.support.CoachTesting.activeSection;
import static app.relentless.coach.support.CoachTesting.consentedUser;
import static app.relentless.coach.support.CoachTesting.section;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.coach.CoachTask;
import app.relentless.coach.CoachTasks;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** Context that may be out of date reaches the briefing and weekly review (FR-CTX-07). */
class RefreshSuggestionsIntegrationTest extends IntegrationTest {

    @Autowired
    private RefreshSuggestions refresh;

    @Autowired
    private CoachTasks tasks;

    @Test
    void aGoalWhoseDateHasPassedIsInTheBriefingButNotAnAnswer() {
        TestUser user = consentedUser(api);
        LocalDate today = LocalDate.now(ZoneId.of("Australia/Sydney"));
        activeSection(api, user, "goals_phases", "Phase one: lose 6 kg.");
        JsonNode goals = section(api, user, "goals_phases");
        assertThat(api.patch(
                        "/api/v1/context/sections/" + goals.get("id").stringValue(),
                        user.accessToken(),
                        Map.of(
                                "expectedVersion",
                                goals.get("version").intValue(),
                                "validity",
                                Map.of(
                                        "from",
                                        today.minusDays(60).toString(),
                                        "to",
                                        today.minusDays(1).toString()))))
                .hasStatusOk();

        assertThat(refresh.block(user.id(), tasks.get(CoachTask.BRIEFING), today))
                .hasValueSatisfying(block -> assertThat(block)
                        .startsWith("<refresh")
                        .contains("The goal date has passed")
                        .endsWith("</refresh>"));
        assertThat(refresh.block(user.id(), tasks.get(CoachTask.WEEKLY_REVIEW), today))
                .isPresent();
        assertThat(refresh.block(user.id(), tasks.get(CoachTask.ASK), today)).isEmpty();
        assertThat(refresh.block(consentedUser(api).id(), tasks.get(CoachTask.BRIEFING), today))
                .isEmpty();
    }
}
