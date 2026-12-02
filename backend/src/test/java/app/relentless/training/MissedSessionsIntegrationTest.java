package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Only what was done (FR-TRN-45): a block with planned sessions and none done counts for nothing, and
 * reading Train, the reports, the stats and the day view writes no session.
 */
class MissedSessionsIntegrationTest extends IntegrationTest {

    @Test
    void aPlannedSessionThatWasntDoneStaysMissed() {
        TrainingFixture f = TrainingFixture.library(api);
        String token = f.user.accessToken();
        JsonNode block = f.createBlock("Planned only");
        LocalDate today = LocalDate.now(ZoneId.of("Australia/Sydney"));
        LocalDate start = today.minusWeeks(3);
        ownerJdbc()
                .update(
                        "update app.block set start_date = ? where id = ?::uuid",
                        start,
                        block.get("id").stringValue());

        // Everything that shows Train, the reports, the stats and the day.
        for (String path : List.of(
                "/api/v1/training/next",
                "/api/v1/training/block-grid",
                "/api/v1/training/reports/sessions",
                "/api/v1/workouts",
                "/api/v1/session-categories",
                "/api/v1/stats/days/" + today.minusDays(7))) {
            api.get(path, token);
        }

        assertThat(count("activity_entry", f)).isZero();
        assertThat(count("workout_session", f)).isZero();
        String window = "&window=range:" + start + ".." + today.minusDays(1) + "&aggregation=sum";
        JsonNode categories =
                api.body(api.get("/api/v1/session-categories", token)).get("categories");
        List<String> metrics = new java.util.ArrayList<>(List.of("activity.activeMinutes", "energy.workouts"));
        for (JsonNode category : categories) {
            category.get("metrics").forEach(m -> metrics.add(m.get("metric").stringValue()));
            for (JsonNode type : category.get("types")) {
                type.get("metrics").forEach(m -> metrics.add(m.get("metric").stringValue()));
            }
        }
        api.body(api.get("/api/v1/session-categories", token))
                .get("olderMetrics")
                .forEach(m -> metrics.add(m.get("metric").stringValue()));
        for (String metric : metrics) {
            JsonNode sum = api.body(api.get("/api/v1/stats?metric=" + metric + window, token));
            assertThat(sum.get("value").isNull() || sum.get("value").doubleValue() == 0)
                    .as(metric)
                    .isTrue();
        }
    }

    private static int count(String table, TrainingFixture f) {
        return ownerJdbc()
                .queryForObject("select count(*) from app." + table + " where user_id = ?", Integer.class, f.user.id());
    }
}
