package app.relentless.stats;

import static app.relentless.support.Consents.consentedUser;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The person's own figures for setting goals (FR-GOAL-14), from made-up watch days. */
class YourFiguresIntegrationTest extends IntegrationTest {

    @Autowired
    private YourFigures figures;

    @Test
    void aMetricWithDataOnMostDaysIsTheirsWithItsAverageAndDirection() {
        TestUser user = consentedUser(api);
        // 15 days: 7 in the earlier half of the 30 at 6,000, and 8 in the later half at 7,000.
        for (int i = 16; i <= 22; i++) {
            steps(user, i, 6000);
        }
        for (int i = 2; i <= 9; i++) {
            steps(user, i, 7000);
        }

        YourFigures.YourFigure steps = figures.of(user.id()).stream()
                .filter(f -> f.metric().equals("activity.steps"))
                .findFirst()
                .orElseThrow();

        assertThat(steps.kind()).isEqualTo(YourFigures.FigureKind.AVERAGE);
        assertThat(steps.days()).isEqualTo(15);
        assertThat(steps.figure()).isCloseTo(98000.0 / 15, org.assertj.core.data.Offset.offset(1e-6));
        assertThat(steps.direction()).isEqualTo(YourFigures.Direction.UP);
        assertThat(steps.change()).isEqualTo(1000.0);
    }

    @Test
    void tooFewDaysAndTodaysPartialDayDontCount() {
        TestUser user = consentedUser(api);
        for (int i = 1; i <= 13; i++) {
            steps(user, i, 8000);
        }
        // Today, still open, isn't one of the days.
        steps(user, 0, 500);

        assertThat(figures.of(user.id())).noneMatch(f -> f.metric().equals("activity.steps"));
    }

    private void steps(TestUser user, int daysAgo, int steps) {
        LocalDate today = LocalDate.now(ZoneId.of(TestApi.TIMEZONE));
        ownerJdbc()
                .update(
                        "insert into app.activity_entry (id, user_id, occurred_on, type, description, steps,"
                                + " source, provenance, confidence) values (?, ?, ?, 'steps', 'Watch', ?,"
                                + " 'HEALTH_CONNECT', 'PRECISE', 1)",
                        UUID.randomUUID(),
                        user.id(),
                        today.minusDays(daysAgo),
                        steps);
    }
}
