package app.relentless.stats.working;

import static app.relentless.coach.support.CoachTesting.events;
import static app.relentless.coach.support.CoachTesting.last;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.coach.support.RecordedClaudeGateway;
import app.relentless.stats.FakeEntries;
import app.relentless.stats.FakeEntriesConfig;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import com.anthropic.core.ObjectMappers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** Ask about this figure on a Show the working sheet (FR-TRD-11). */
@Import(FakeEntriesConfig.class)
class WorkingAskIntegrationTest extends IntegrationTest {

    private static final String QUESTIONS = "/api/v1/stats/working/questions";

    @Autowired
    private RecordedClaudeGateway claude;

    @Autowired
    private FakeEntries entries;

    private TestUser user;

    @BeforeEach
    void setUp() {
        claude.reset();
        user = Consents.consentedUser(api);
        entries.loadSheetFixture(user.id());
        api.patch("/api/v1/settings", user.accessToken(), Map.of("bmr.startKcal", 2200, "bmr.windowDays", 7));
    }

    @AfterEach
    void nothingLeftToPlay() {
        assertThat(claude.remaining()).as("recorded responses not used").isZero();
    }

    @Test
    void theAnswerComesFromTheWorkingAndOffersOnlyACheckedChange() {
        claude.play("working-ask");

        JsonNode answer = last(events(api, json, ask("Why did my resting burn drop so much?", null)))
                .data();

        assertThat(answer.get("task").stringValue()).isEqualTo("working_ask");
        String body = answer.get("bodyMd").stringValue();
        // The change the tool checked is kept as a Preview button; one the coach wrote itself isn't.
        assertThat(body)
                .contains("{{preview:bmr.windowDays=21|Days it looks back|7}}")
                .doesNotContain("bmr.windowDays=2}}");
        assertThat(answer.get("stats"))
                .singleElement()
                .satisfies(ref -> assertThat(ref.get("tool").stringValue()).isEqualTo("get_working"));
        // The message names the figure and its day.
        assertThat(request(0).get("messages").get(0).get("content").stringValue())
                .startsWith("<working_figure figure=\"bmr.estimate\" date=\"2026-08-08\"/>")
                .endsWith("Why did my resting burn drop so much?");
        // get_working gave the coach the card, the ranges and the settings' plain names.
        String working = request(1).toString();
        assertThat(working).contains("cantTell", "Days it looks back", "allowed", "from 7 to");
        // A value outside the range was refused, with the range.
        assertThat(request(2).toString()).contains("Allowed: from");
        // Nothing was applied.
        assertThat(windowDays()).isEqualTo(7);
    }

    @Test
    void onlyAFigureWithASheetCanBeAskedAbout() {
        assertThat(ask("What's this?", null, "aggregate")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(ask("What's this?", null, "made.up")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(ask(" ", null)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void onlyAnAnswerAboutAFigureCanBeFollowedUp() {
        assertThat(ask("And then?", UUID.randomUUID().toString())).hasStatus(HttpStatus.NOT_FOUND);
    }

    private JsonNode request(int index) {
        return json.readTree(ObjectMappers.jsonMapper()
                .valueToTree(claude.requests().get(index)._body())
                .toString());
    }

    private int windowDays() {
        for (JsonNode s :
                api.body(api.get("/api/v1/settings", user.accessToken())).get("settings")) {
            if (s.get("key").stringValue().equals("bmr.windowDays")) {
                return s.get("value").intValue();
            }
        }
        throw new AssertionError("No setting bmr.windowDays");
    }

    private MvcTestResult ask(String question, String followUpOf) {
        return ask(question, followUpOf, "bmr.estimate");
    }

    private MvcTestResult ask(String question, String followUpOf, String figure) {
        Map<String, Object> body = new HashMap<>();
        body.put("figure", figure);
        body.put("date", "2026-08-08");
        body.put("question", question);
        body.put("followUpOf", followUpOf);
        return api.post(QUESTIONS, user.accessToken(), body);
    }
}
