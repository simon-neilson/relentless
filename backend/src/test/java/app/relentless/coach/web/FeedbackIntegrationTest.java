package app.relentless.coach.web;

import static app.relentless.coach.support.CoachTesting.consentedUser;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.coach.support.RecordedClaudeGateway;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import com.anthropic.core.ObjectMappers;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** Post-log feedback (FR-COACH-02). */
class FeedbackIntegrationTest extends IntegrationTest {

    private static final String FEEDBACK = "/api/v1/coach/feedback";

    @Autowired
    private RecordedClaudeGateway claude;

    private TestUser user;

    @BeforeEach
    void setUp() {
        claude.reset();
        user = consentedUser(api);
    }

    @AfterEach
    void nothingLeftToPlay() {
        assertThat(claude.remaining()).as("recorded responses not used").isZero();
    }

    @Test
    void aLogGetsAShortReactionAtLowEffort() {
        claude.play("feedback");

        MvcTestResult result = api.post(FEEDBACK, user.accessToken(), Map.of("logged", "2 flat whites and a banana"));

        assertThat(result).hasStatusOk();
        JsonNode reaction = api.body(result);
        assertThat(reaction.get("task").stringValue()).isEqualTo("post_log_feedback");
        assertThat(reaction.get("bodyMd").stringValue()).startsWith("Good start");
        JsonNode request = json.readTree(ObjectMappers.jsonMapper()
                .valueToTree(claude.requests().getFirst()._body())
                .toString());
        assertThat(request.get("output_config").get("effort").stringValue()).isEqualTo("low");
        assertThat(request.get("messages").get(0).get("content").stringValue())
                .isEqualTo("I've just logged this:\n2 flat whites and a banana");
    }

    @Test
    void turnedOffThereIsNoReactionAndNoCall() {
        api.patch("/api/v1/settings", user.accessToken(), Map.of("feedback.postLog", false));

        assertThat(api.post(FEEDBACK, user.accessToken(), Map.of("logged", "a banana")))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(claude.requests()).isEmpty();
    }

    @Test
    void withoutConsentToAiProcessingThereIsNoReaction() {
        TestUser noAi = api.registerUser();

        assertThat(api.post(FEEDBACK, noAi.accessToken(), Map.of("logged", "a banana")))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void whilePausedThereIsNoReaction() {
        api.patch("/api/v1/settings", user.accessToken(), Map.of("ai.monthlyBudgetAud", 0));

        assertThat(api.post(FEEDBACK, user.accessToken(), Map.of("logged", "a banana")))
                .hasStatus(HttpStatus.NO_CONTENT);
    }
}
