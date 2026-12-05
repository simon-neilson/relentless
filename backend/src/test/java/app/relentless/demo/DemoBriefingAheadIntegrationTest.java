package app.relentless.demo;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/**
 * Opening a demo starts today's briefing behind the person (FR-ACC-12, FR-COACH-01), so their first
 * look at Coach finds it being written or ready rather than waiting on the AI.
 */
@TestPropertySource(properties = "relentless.demo.briefing-ahead=true")
class DemoBriefingAheadIntegrationTest extends IntegrationTest {

    @Test
    void openingADemoStartsTodaysBriefing() throws InterruptedException {
        JsonNode profile = null;
        for (JsonNode p : api.body(api.get("/api/v1/auth/demo", null)).get("profiles")) {
            if (p.get("name").asString().startsWith("Greg")) {
                profile = p;
            }
        }
        assertThat(profile).isNotNull();
        String access = api.body(api.post(
                        "/api/v1/auth/demo",
                        null,
                        Map.of("profileId", profile.get("id").asString(), "timezone", TestApi.TIMEZONE)))
                .get("accessToken")
                .asString();

        JsonNode briefing = null;
        for (int i = 0; i < 60 && (briefing == null || briefing.isNull()); i++) {
            briefing = api.body(api.get("/api/v1/briefings/today", access)).get("briefing");
            if (briefing == null || briefing.isNull()) {
                Thread.sleep(500);
            }
        }
        assertThat(briefing).isNotNull();
        assertThat(briefing.isNull()).as("a briefing is being written or ready").isFalse();
        assertThat(briefing.get("status").asString()).isIn("GENERATING", "READY");
    }
}
