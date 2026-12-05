package app.relentless.stats;

import static app.relentless.support.Consents.consentedUser;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.engine.DayRules;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import app.relentless.support.WaitingValues;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Your normal (FR-TRD-13), from made-up watch days. */
class YourNormalIntegrationTest extends IntegrationTest {

    @Autowired
    private YourNormal normal;

    @Test
    void theMiddleHalfOfTheDaysBeforeTheShownDayIsTheNormal() {
        TestUser user = consentedUser(api);
        // 20 days before today at 5,000 to 9,750 steps, in 250s, and 12,000 today.
        for (int i = 1; i <= 20; i++) {
            steps(user, i, 5000 + (i - 1) * 250);
        }
        steps(user, 0, 12000);
        LocalDate today = today();

        StatsApi.MetricNormals found = normal.normals(user.id(), today, List.of("activity.steps", "sleep.duration"));

        assertThat(found.normals()).hasSize(1);
        StatsApi.MetricNormal steps = found.normals().getFirst();
        assertThat(steps.metric()).isEqualTo("activity.steps");
        assertThat(steps.days()).isEqualTo(20);
        assertThat(steps.low()).isEqualTo(6187.5);
        assertThat(steps.high()).isEqualTo(8562.5);
        assertThat(steps.median()).isEqualTo(7375.0);
        assertThat(steps.value()).isEqualTo(12000.0);
        assertThat(steps.lowest()).isEqualTo(5000.0);
        assertThat(steps.highest()).isEqualTo(12000.0);
    }

    @Test
    void tooFewDaysHaveNoNormal() {
        TestUser user = consentedUser(api);
        for (int i = 1; i <= 13; i++) {
            steps(user, i, 8000);
        }

        assertThat(normal.normals(user.id(), today(), List.of("activity.steps")).normals())
                .isEmpty();
    }

    @Test
    void theEndpointAnswersForTheSignedInPerson() {
        TestUser user = consentedUser(api);
        for (int i = 1; i <= 14; i++) {
            steps(user, i, 7000);
        }

        var body = api.body(
                api.get("/api/v1/stats/normal?date=" + today() + "&metrics=activity.steps", user.accessToken()));

        assertThat(body.get("normals").get(0).get("low").asDouble()).isEqualTo(7000.0);
    }

    /** Today as the app has it: until the day's cut-off hour (3 AM), it's still yesterday. */
    private static LocalDate today() {
        return DayRules.today(Instant.now(), ZoneId.of(TestApi.TIMEZONE), 3);
    }

    private void steps(TestUser user, int daysAgo, int steps) {
        WaitingValues.insertActivity(
                ownerJdbc(),
                user.id(),
                today().minusDays(daysAgo),
                Map.of("type", "steps", "description", "Watch", "steps", steps));
    }
}
