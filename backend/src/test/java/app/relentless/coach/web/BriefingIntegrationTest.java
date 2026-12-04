package app.relentless.coach.web;

import static app.relentless.coach.support.CoachTesting.activeSection;
import static app.relentless.coach.support.CoachTesting.consentedUser;
import static app.relentless.coach.support.CoachTesting.events;
import static app.relentless.coach.support.CoachTesting.last;
import static app.relentless.coach.support.CoachTesting.section;
import static app.relentless.coach.support.CoachTesting.streamedText;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.coach.support.CoachTesting.Event;
import app.relentless.coach.support.RecordedClaudeGateway;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import com.anthropic.core.ObjectMappers;
import com.anthropic.models.beta.messages.MessageCreateParams;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** The daily briefing, end to end against recorded Claude responses (FR-COACH-01, FR-COACH-06, FR-COACH-07). */
class BriefingIntegrationTest extends IntegrationTest {

    private static final String TODAY = "/api/v1/briefings/today";

    @Autowired
    private RecordedClaudeGateway claude;

    private TestUser user;

    @BeforeEach
    void setUp() {
        claude.reset();
        user = consentedUser(api);
        api.patch("/api/v1/me", user.accessToken(), Map.of("preferredName", "Sam"));
        activeSection(api, user, "nutrition", "Protein at least 160 g a day.");
        activeSection(api, user, "goals_phases", "Phase one: lose 6 kg by March.");
        activeSection(api, user, "logging_style", "Ask at most one question per log.");
    }

    @AfterEach
    void nothingLeftToPlay() {
        assertThat(claude.remaining()).as("recorded responses not used").isZero();
    }

    @Test
    void beforeTheFirstOpenOfTheDayThereIsNoBriefingYet() {
        JsonNode today = api.body(api.get(TODAY, user.accessToken()));

        assertThat(today.get("briefing").isNull()).isTrue();
        assertThat(today.get("availability").stringValue()).isEqualTo("AVAILABLE");
        assertThat(today.get("budget").get("state").stringValue()).isEqualTo("OK");
    }

    @Test
    void theBriefingStreamsInAndEveryFigureCitesTheStatBehindIt() {
        claude.play("briefing");

        List<Event> stream = events(api, json, api.post(TODAY, user.accessToken(), null));

        assertThat(stream).extracting(Event::name).contains("phase", "text").endsWith("done");
        JsonNode briefing = last(stream).data();
        assertThat(briefing.get("status").stringValue()).isEqualTo("READY");
        assertThat(briefing.get("task").stringValue()).isEqualTo("briefing");
        assertThat(briefing.get("bodyMd").stringValue())
                .startsWith("## Headline")
                .contains("0.6 kg {{stat:s1}}")
                .isEqualTo(streamedText(stream));
        assertThat(briefing.get("stats").findValuesAsString("id")).containsExactly("s1", "s2", "s3", "s4");
        JsonNode weight = briefing.get("stats").get(0);
        assertThat(weight.get("tool").stringValue()).isEqualTo("get_stats");
        assertThat(weight.get("label").stringValue()).isEqualTo("weight.trend · delta · last 7 days");
        assertThat(weight.get("value").decimalValue()).isEqualByComparingTo(new BigDecimal("-0.6"));
        assertThat(weight.get("unit").stringValue()).isEqualTo("kg");
        assertThat(weight.get("from").stringValue()).isEqualTo("2026-11-22");
        assertThat(weight.get("coverage").doubleValue()).isEqualTo(0.86);
        assertThat(briefing.get("uncitedFigures")).isEmpty();
        assertThat(briefing.get("alerts")).isEmpty();

        JsonNode today = api.body(api.get(TODAY, user.accessToken()));
        assertThat(today.get("briefing").get("id").stringValue())
                .isEqualTo(briefing.get("id").stringValue());
    }

    @Test
    void theRequestFollowsTheSpecsPromptLayout() {
        claude.play("briefing");

        api.post(TODAY, user.accessToken(), null);

        List<MessageCreateParams> requests = claude.requests();
        assertThat(requests).hasSize(2);
        JsonNode request = body(requests.getFirst());
        // §6.2, D66: Haiku 5.5 at high effort. Haiku has no server-side refusal fallback, so none is
        // asked for; a refusal escalates instead (§6.6).
        assertThat(request.get("model").stringValue()).isEqualTo("claude-haiku-5-5");
        assertThat(request.get("output_config").get("effort").stringValue()).isEqualTo("high");
        assertThat(request.has("fallbacks")).isFalse();
        assertThat(request.has("thinking"))
                .as("Haiku 5.5 thinks adaptively by default")
                .isFalse();
        // §6.3: tools in a fixed order, then the system prompt with cache breakpoints on both blocks.
        assertThat(request.get("tools")
                        .valueStream()
                        .map(tool -> tool.get("name").stringValue()))
                .startsWith("get_stats", "get_trend", "get_day")
                .endsWith(
                        "get_session_types",
                        "propose_session_category",
                        "propose_session_type",
                        "get_money",
                        "get_money_records");
        JsonNode system = request.get("system");
        assertThat(system).hasSize(2);
        // Two breakpoints (§6.3): the shared instructions, then the user's part.
        assertThat(system.get(0).get("cache_control").get("type").stringValue()).isEqualTo("ephemeral");
        assertThat(system.get(1).get("cache_control").get("type").stringValue()).isEqualTo("ephemeral");
        String context = system.get(1).get("text").stringValue();
        assertThat(context)
                .contains("Preferred name: Sam")
                .contains("<section type=\"nutrition\" title=\"Nutrition\">\nProtein at least 160 g a day.")
                .contains("<section type=\"goals_phases\"")
                // FR-CTX-05: Logging style isn't in the briefing's scope; Reports falls back to the default.
                .doesNotContain("Ask at most one question")
                .contains("<section type=\"reports\" title=\"Reports\" note=\"The app's default layout")
                .doesNotContain(user.email());
        // FR-COACH-07: the time comes after the cache breakpoint, as a system message.
        JsonNode messages = request.get("messages");
        assertThat(messages.get(0).get("role").stringValue()).isEqualTo("user");
        assertThat(messages.get(1).get("role").stringValue()).isEqualTo("system");
        assertThat(messages.get(1).get("content").stringValue())
                .startsWith("Now: ")
                .contains("Australia/Sydney");

        // §6.5: the second round replays the first answer as it came, thinking block included.
        JsonNode second = body(requests.get(1));
        JsonNode replayed = second.get("messages").get(2);
        assertThat(replayed.get("role").stringValue()).isEqualTo("assistant");
        assertThat(replayed.get("content").get(0).get("signature").stringValue())
                .isEqualTo("rec-sig-briefing-01");
        JsonNode results = second.get("messages").get(3).get("content");
        assertThat(results).hasSize(5);
        assertThat(results.get(0).get("content").stringValue()).startsWith("{\"ref\":\"s1\"");
        // get_sync_status is M5's real tool, connected through ConnectedTools: a new user has no data yet.
        assertThat(results.get(4).get("content").stringValue())
                .contains("\"types\":[")
                .contains("\"status\":\"no_data\"");
    }

    @Test
    void confirmedTargetsFollowTheContextInThePrompt() {
        UUID nutrition =
                UUID.fromString(section(api, user, "nutrition").get("id").stringValue());
        assertThat(api.post(
                        "/api/v1/context/sections/" + nutrition + "/targets",
                        user.accessToken(),
                        Map.of(
                                "name", "Daily protein",
                                "metric", "protein_g",
                                "comparator", "AT_LEAST",
                                "value", 160,
                                "unit", "g",
                                "cadence", "DAILY")))
                .hasStatus(HttpStatus.CREATED);
        claude.play("briefing");

        api.post(TODAY, user.accessToken(), null);

        String context = body(claude.requests().getFirst())
                .get("system")
                .get(1)
                .get("text")
                .stringValue();
        assertThat(context)
                .contains("<targets note=\"Confirmed by the user; measure against these.\">\n- Daily protein: at"
                        + " least 160 g a day (from Nutrition)\n</targets>")
                .endsWith("</user_context>");
    }

    @Test
    void anUncitedFigureIsSentBackToBeFixed() {
        claude.play("briefing-uncited");

        List<Event> stream = events(api, json, api.post(TODAY, user.accessToken(), null));

        assertThat(stream).extracting(Event::name).contains("reset");
        JsonNode briefing = last(stream).data();
        assertThat(briefing.get("bodyMd").stringValue()).doesNotContain("2,700");
        assertThat(briefing.get("uncitedFigures")).isEmpty();
        JsonNode correction = body(claude.requests().get(2)).get("messages").get(5);
        assertThat(correction.get("role").stringValue()).isEqualTo("user");
        assertThat(correction.get("content").stringValue())
                .contains("2,700 kcal")
                .contains("no citation");
    }

    @Test
    void aReadyBriefingIsSentAgainWithoutCallingClaude() {
        claude.play("briefing");
        api.post(TODAY, user.accessToken(), null);

        List<Event> again = events(api, json, api.post(TODAY, user.accessToken(), null));

        assertThat(again).extracting(Event::name).containsExactly("done");
        assertThat(claude.requests()).hasSize(2);
    }

    @Test
    void onDemandABriefingCanBeWrittenAgain() {
        claude.play("briefing");
        api.post(TODAY, user.accessToken(), null);
        claude.play("briefing");

        List<Event> again = events(api, json, api.post(TODAY + "?regenerate=true", user.accessToken(), null));

        assertThat(last(again).name()).isEqualTo("done");
        assertThat(claude.requests()).hasSize(4);
    }

    @Test
    void aRefusalEndsTheStreamWithAnErrorAndNothingHalfWritten() {
        // Haiku declines and has no server-side fallback, so the run moves to Sonnet (§6.6), which
        // declines too.
        claude.play("refusal");
        claude.play("refusal");

        List<Event> stream = events(api, json, api.post(TODAY, user.accessToken(), null));

        Event error = last(stream);
        assertThat(error.name()).isEqualTo("error");
        assertThat(error.data().get("code").stringValue()).isEqualTo("REFUSED");
        JsonNode failed = api.body(api.get(TODAY, user.accessToken())).get("briefing");
        assertThat(failed.get("status").stringValue()).isEqualTo("FAILED");
        assertThat(failed.get("failure").stringValue()).isEqualTo("REFUSED");
        assertThat(failed.get("bodyMd").stringValue()).isEmpty();
        assertThat(claude.requests())
                .extracting(r -> body(r).get("model").stringValue())
                .containsExactly("claude-haiku-5-5", "claude-sonnet-5-5");
    }

    @Test
    void withoutConsentToAiProcessingTheCoachDoesntRun() {
        TestUser noAi = api.registerUser();

        assertThat(api.body(api.get(TODAY, noAi.accessToken()))
                        .get("availability")
                        .stringValue())
                .isEqualTo("AI_CONSENT_NEEDED");
        MvcTestResult refused = api.post(TODAY, noAi.accessToken(), null);
        assertThat(refused).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(api.body(refused).get("code").stringValue()).isEqualTo("AI_CONSENT_NEEDED");
    }

    @Test
    void onceTheBudgetIsUsedUpTheCoachPauses() {
        api.patch("/api/v1/settings", user.accessToken(), Map.of("ai.monthlyBudgetAud", 0));

        assertThat(api.body(api.get(TODAY, user.accessToken()))
                        .get("availability")
                        .stringValue())
                .isEqualTo("BUDGET_PAUSED");
        MvcTestResult paused = api.post(TODAY, user.accessToken(), null);
        assertThat(paused).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(api.body(paused).get("code").stringValue()).isEqualTo("BUDGET_PAUSED");
    }

    @Test
    void theBriefingIsStoredEncryptedAndIsInTheExport() {
        claude.play("briefing");
        api.post(TODAY, user.accessToken(), null);

        String stored = ownerJdbc()
                .queryForObject("select body_md from app.coach_output where user_id = ?", String.class, user.id());
        assertThat(stored).startsWith("v1.").doesNotContain("Headline");
        JsonNode exported = api.body(api.post("/api/v1/me/export", user.accessToken(), null))
                .get("sections")
                .get("coaching");
        assertThat(exported).hasSize(1);
        assertThat(exported.get(0).get("bodyMd").stringValue()).startsWith("## Headline");
    }

    @Test
    void oneUserCantReadAnothersBriefing() {
        claude.play("briefing");
        String id = last(events(api, json, api.post(TODAY, user.accessToken(), null)))
                .data()
                .get("id")
                .stringValue();
        TestUser other = consentedUser(api);

        assertThat(api.get("/api/v1/briefings/" + id, other.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.get("/api/v1/briefings/" + id, user.accessToken())).hasStatusOk();
    }

    /** A request's JSON body, as it would be sent to Claude. */
    private JsonNode body(MessageCreateParams params) {
        return json.readTree(
                ObjectMappers.jsonMapper().valueToTree(params._body()).toString());
    }
}
