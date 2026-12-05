package app.relentless.stats;

import app.relentless.fixtures.ApiRecorder;
import app.relentless.fixtures.PhoneFixturesIntegrationTest;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

/**
 * Records the stats answers the phone's FakeStats is held to (mobile/test/fixtures/api/stats.json, see {@link
 * ApiRecorder}): Today, Trends and Show the working over the sheet-shaped made-up history. The phone keeps its own
 * design-canvas figures; its test checks they come in the same shape as these.
 */
@Import(FakeEntriesConfig.class)
class StatsPhoneFixturesIntegrationTest extends IntegrationTest {

    /** The made-up history's last day; the clock stands the morning after, so every window is the same each run. */
    private static final LocalDate LAST_DAY = LocalDate.of(2026, 8, 8);

    @Autowired
    private FakeEntries entries;

    @BeforeEach
    void stopTheClock() {
        clock.pin(LAST_DAY.plusDays(1)
                .atTime(PhoneFixturesIntegrationTest.CLOCK_TIME)
                .toInstant(ZoneOffset.UTC));
    }

    @Test
    void stats() throws IOException {
        TestUser user = api.registerUser();
        entries.loadSheetFixture(user.id());
        api.patch("/api/v1/settings", user.accessToken(), Map.of("bmr.startKcal", 2200));
        // The history's dates are fixed, so the recorder moves none of them.
        ApiRecorder r = new ApiRecorder(api, json, user, ApiRecorder.ANCHOR);
        String day = LAST_DAY.toString();
        r.get("/api/v1/stats/days/" + day);
        r.get("/api/v1/stats/days/" + day + "/tiles?metrics=intake.kcal&metrics=weight.trend&metrics=activity.steps");
        r.get("/api/v1/days/" + day);
        r.get("/api/v1/metrics/key");
        r.get("/api/v1/metrics/states?metrics=intake.kcal&metrics=activity.steps&metrics=sleep.duration");
        r.get("/api/v1/trends/with-data?metrics=intake.kcal&metrics=weight.trend&metrics=alcohol.days&window=all");
        r.get("/api/v1/trends?metric=weight.trend&window=all");
        r.get("/api/v1/trends?metric=intake.kcal&window=last:28");
        r.get("/api/v1/stats?metric=workouts.count&window=all&aggregation=perWeek");
        r.get("/api/v1/trends/body-energy?window=last:28");
        r.get("/api/v1/trends/estimates");
        r.get("/api/v1/trends/estimates/visceralFat");
        r.get("/api/v1/trends/estimates/waistToHeight");
        r.get("/api/v1/stats/explain?figure=bmr.estimate&date=" + day);
        r.get("/api/v1/stats/working/suggestions?figure=bmr.estimate&date=" + day);
        r.get("/api/v1/calc-profiles");
        r.post(
                "/api/v1/calc-profiles/preview",
                Map.of("figure", "bmr.estimate", "window", "last:28", "changes", Map.of("bmr.windowDays", 28)));
        r.finish(
                "stats",
                "Today, Trends and Show the working over a made-up history from December to August: the"
                        + " shapes the phone's FakeStats is held to.");
    }
}
