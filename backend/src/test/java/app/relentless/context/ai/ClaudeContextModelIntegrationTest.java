package app.relentless.context.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.ai.AiTestConfig;
import app.relentless.ai.RecordedClaude;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import com.anthropic.core.ObjectMappers;
import com.anthropic.models.messages.MessageCreateParams;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.JsonNode;

/**
 * "Your coach" on the AI core (SPEC §6.2, FR-AI-01, FR-SET-04, §6.8): the real context model, with
 * recorded responses in place of Claude.
 */
@Import(AiTestConfig.class)
class ClaudeContextModelIntegrationTest extends IntegrationTest {

    private static final Map<String, Object> SCHEMA = Map.of(
            "type",
            "object",
            "properties",
            Map.of("question", Map.of("type", "string")),
            "required",
            List.of("question"),
            "additionalProperties",
            false);

    @Autowired
    private ClaudeContextModel model;

    @Autowired
    private RecordedClaude claude;

    @Autowired
    private AiTestConfig.StubBudget budget;

    @AfterEach
    void reset() {
        claude.reset();
        budget.paused.clear();
    }

    @Test
    void usesTheUsersTaskSettingsAndRecordsTheCallInTheLedger() {
        TestUser user = Consents.consentedUser(api);
        api.patch(
                "/api/v1/ai/tasks/interview", user.accessToken(), Map.of("model", "claude-opus-5-5", "effort", "high"));
        claude.enqueue("context/json_answer");

        JsonNode answer = model.generate(request(user));

        assertThat(answer.get("question").stringValue()).isEqualTo("How many days a week do you train?");
        JsonNode sent = body(claude.requests().get(0));
        assertThat(sent.get("model").stringValue()).isEqualTo("claude-opus-5-5");
        assertThat(sent.get("output_config").get("effort").stringValue()).isEqualTo("high");
        assertThat(sent.get("max_tokens").asLong()).isEqualTo(8192);
        assertThat(ownerJdbc()
                        .queryForList(
                                "select task, model, input_tokens, cache_read_tokens, escalated from app.usage_ledger"
                                        + " where user_id = ?",
                                user.id()))
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.get("task")).isEqualTo("interview");
                    assertThat(row.get("model")).isEqualTo("claude-opus-5-5");
                    assertThat(row.get("input_tokens")).isEqualTo(900L);
                    assertThat(row.get("cache_read_tokens")).isEqualTo(600L);
                    assertThat(row.get("escalated")).isEqualTo(false);
                });
        // The usage screen counts it with every other task.
        JsonNode usage = api.body(api.get("/api/v1/usage", user.accessToken()));
        assertThat(usage.toString()).contains("interview");
    }

    @Test
    void aRefusalIsRetriedOnTheEscalationModelAndBothCallsAreRecorded() {
        TestUser user = Consents.consentedUser(api);
        claude.enqueue("context/refusal", "context/json_answer");

        model.generate(request(user));

        assertThat(claude.requests()).hasSize(2);
        assertThat(body(claude.requests().get(1)).get("model").stringValue()).isEqualTo("claude-opus-5-5");
        assertThat(ownerJdbc()
                        .queryForList(
                                "select escalated from app.usage_ledger where user_id = ? order by at",
                                Boolean.class,
                                user.id()))
                .containsExactly(false, true);
    }

    @Test
    void aPausedBudgetStopsTheCallBeforeClaude() {
        TestUser user = Consents.consentedUser(api);
        budget.paused.add(user.id());

        assertThatThrownBy(() -> model.generate(request(user)))
                .isInstanceOfSatisfying(
                        ErrorResponseException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
        assertThat(claude.requests()).isEmpty();
    }

    @Test
    void aTaskTurnedOffDoesntRun() {
        TestUser user = Consents.consentedUser(api);
        api.patch("/api/v1/ai/tasks/interview", user.accessToken(), Map.of("enabled", false));

        assertThatThrownBy(() -> model.generate(request(user)))
                .isInstanceOfSatisfying(
                        ErrorResponseException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(claude.requests()).isEmpty();
    }

    private static ContextModel.Request request(TestUser user) {
        return new ContextModel.Request(
                user.id(), ContextModel.INTERVIEW, "Ask one question.", "", "<data>nothing yet</data>", SCHEMA);
    }

    private JsonNode body(MessageCreateParams params) {
        try {
            return json.readTree(ObjectMappers.jsonMapper().writeValueAsString(params._body()));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
