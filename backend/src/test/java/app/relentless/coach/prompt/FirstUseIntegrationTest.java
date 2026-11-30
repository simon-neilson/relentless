package app.relentless.coach.prompt;

import static app.relentless.coach.support.CoachTesting.consentedUser;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.coach.CoachTask;
import app.relentless.coach.CoachTasks;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

/** The coach knows when the user started, so it never asks about the time before (FR-BACK-07). */
class FirstUseIntegrationTest extends IntegrationTest {

    @Autowired
    private FirstUse firstUse;

    @Autowired
    private CoachTasks tasks;

    @Test
    void theStartIsWhenTheFirstEntryWasRecordedNotTheDayItsFor() {
        TestUser user = consentedUser(api);
        LocalDate today =
                LocalDateTime.now(ZoneId.of("Australia/Sydney")).minusHours(3).toLocalDate();

        assertThat(firstUse.block(user.id(), tasks.get(CoachTask.BRIEFING), today))
                .hasValueSatisfying(block -> assertThat(block).contains("hasn't logged anything yet"));

        assertThat(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "FOOD",
                                        "occurredOn",
                                        today.minusDays(9).toString(),
                                        "description",
                                        "Dinner",
                                        "food",
                                        Map.of("kcal", 700))))))
                .hasStatus(HttpStatus.CREATED);

        assertThat(firstUse.block(user.id(), tasks.get(CoachTask.ASK), today))
                .hasValueSatisfying(block -> assertThat(block)
                        .startsWith("<started>")
                        .contains("started logging on " + today + ".")
                        .contains("never call them gaps")
                        .endsWith("</started>"));
    }
}
