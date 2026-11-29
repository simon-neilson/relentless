package app.relentless.coach.web;

import static app.relentless.coach.support.CoachTesting.activeSection;
import static app.relentless.coach.support.CoachTesting.consentedUser;
import static app.relentless.coach.support.CoachTesting.events;
import static app.relentless.coach.support.CoachTesting.last;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.coach.support.RecordedClaudeGateway;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;

/**
 * A briefing against the real tools, not the coach's fixtures: the engine's {@code get_stats},
 * training's {@code get_program} and sync's {@code get_sync_status}, from the AI core's registry.
 */
@ActiveProfiles("real-tools")
class RealToolsBriefingIntegrationTest extends IntegrationTest {

    private static final String TODAY = "/api/v1/briefings/today";

    @Autowired
    private RecordedClaudeGateway claude;

    @BeforeEach
    void setUp() {
        claude.reset();
    }

    @AfterEach
    void nothingLeftToPlay() {
        assertThat(claude.remaining()).as("recorded responses not used").isZero();
    }

    @Test
    void theBriefingCitesTheEnginesFigureForThisUserOnly() {
        TestUser measured = user();
        LocalDate yesterday = LocalDate.now(ZoneId.of("Australia/Sydney")).minusDays(1);
        assertThat(api.post(
                        "/api/v1/entries",
                        measured.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "MEASUREMENT",
                                        "occurredOn",
                                        yesterday.toString(),
                                        "measurement",
                                        Map.of("typeKey", "waist", "value", 92.5))))))
                .hasStatus(HttpStatus.CREATED);
        TestUser other = user();

        JsonNode briefing = briefing(measured);

        assertThat(briefing.get("status").stringValue()).isEqualTo("READY");
        JsonNode waist = briefing.get("stats").get(0);
        assertThat(waist.get("tool").stringValue()).isEqualTo("get_stats");
        assertThat(waist.get("label").stringValue()).isEqualTo("measurement.waist · last · last 7 days");
        assertThat(waist.get("value").decimalValue()).isEqualByComparingTo("92.5");
        // The engine's own answer, with the parameter set it used (FR-ENG-04).
        assertThat(waist.get("result").get("paramsHash").stringValue()).isNotBlank();
        JsonNode program = briefing.get("stats").get(1);
        assertThat(program.get("tool").stringValue()).isEqualTo("get_program");
        assertThat(program.get("result").get("active").booleanValue()).isFalse();

        // The same calls for someone else see none of it.
        JsonNode theirs = briefing(other).get("stats").get(0);
        assertThat(theirs.get("value").isNull()).isTrue();
        assertThat(theirs.get("coverage").doubleValue()).isZero();
    }

    private TestUser user() {
        TestUser user = consentedUser(api);
        activeSection(api, user, "goals_phases", "Phase one: lose 6 kg by March.");
        return user;
    }

    private JsonNode briefing(TestUser user) {
        claude.play("briefing-real-tools");
        return last(events(api, json, api.post(TODAY, user.accessToken(), null)))
                .data();
    }
}
