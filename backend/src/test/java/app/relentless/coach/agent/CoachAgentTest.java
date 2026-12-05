package app.relentless.coach.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.coach.CoachTask;
import app.relentless.coach.CoachTaskSettings;
import app.relentless.coach.CoachTasks;
import app.relentless.coach.tools.CoachTool;
import app.relentless.coach.tools.CoachToolbox;
import app.relentless.coach.tools.PendingToolsAccess;
import app.relentless.coach.tools.ToolCall;
import app.relentless.coach.tools.ToolResult;
import app.relentless.coach.usage.UsageRecord;
import app.relentless.coach.usage.UsageRecorder;
import com.anthropic.core.ObjectMappers;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaMessageParam;
import com.anthropic.models.beta.messages.MessageCreateParams;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** The coach's agent loop, against scripted answers (SPEC §6.1, §6.5, §6.6). */
class CoachAgentTest {

    private static final UUID USER = UUID.randomUUID();
    private final JsonMapper json = JsonMapper.builder().build();
    private final Scripted claude = new Scripted();
    private final List<UsageRecord> recorded = new ArrayList<>();
    private final UsageRecorder recorder = (user, record) -> {
        recorded.add(record);
        return BigDecimal.ZERO;
    };
    private final CoachTasks tasks = new CoachTasks();

    @Test
    void aPausedTurnIsSentBackToCarryOn() {
        claude.answer(message("pause_turn", "[]"));
        claude.answer(message("end_turn", "[{\"type\":\"text\",\"text\":\"All done.\"}]"));

        AgentResult result = agent().run(request(List.of(), null), AgentListener.NONE);

        assertThat(result.text()).isEqualTo("All done.");
        assertThat(claude.sent).hasSize(2);
        assertThat(recorded).hasSize(2).allSatisfy(r -> assertThat(r.task()).isEqualTo("briefing"));
        // The question, the paused turn and the finished one: nothing is edited or dropped (§6.5).
        assertThat(result.transcript()).hasSize(3);
    }

    @Test
    void anAnswerCutOffAtTheLengthLimitFails() {
        claude.answer(message("max_tokens", "[{\"type\":\"text\",\"text\":\"Half a brief\"}]"));

        assertThatThrownBy(() -> agent().run(request(List.of(), null), AgentListener.NONE))
                .isInstanceOfSatisfying(
                        CoachAiException.class,
                        e -> assertThat(e.failure()).isEqualTo(CoachAiException.Failure.TRUNCATED));
    }

    @Test
    void endlessToolCallsStopAtTheTasksLimit() {
        int rounds = tasks.get(CoachTask.POST_LOG_FEEDBACK).maxToolRounds();
        for (int i = 0; i <= rounds; i++) {
            claude.answer(message(
                    "tool_use", "[{\"type\":\"tool_use\",\"id\":\"t" + i + "\",\"name\":\"echo\",\"input\":{}}]"));
        }

        assertThatThrownBy(() -> agent().run(
                                request(List.of(echo()), null, tasks.get(CoachTask.POST_LOG_FEEDBACK)),
                                AgentListener.NONE))
                .isInstanceOfSatisfying(
                        CoachAiException.class,
                        e -> assertThat(e.failure()).isEqualTo(CoachAiException.Failure.TOO_MANY_STEPS));
    }

    @Test
    void anUnknownToolOrAFailingToolGoesBackToClaudeAsAnError() {
        claude.answer(message(
                "tool_use",
                "[{\"type\":\"tool_use\",\"id\":\"a\",\"name\":\"nope\",\"input\":{}},"
                        + "{\"type\":\"tool_use\",\"id\":\"b\",\"name\":\"broken\",\"input\":{}}]"));
        claude.answer(message("end_turn", "[{\"type\":\"text\",\"text\":\"Carried on.\"}]"));

        AgentResult result = agent().run(request(List.of(broken()), null), AgentListener.NONE);

        assertThat(result.text()).isEqualTo("Carried on.");
        String results = ObjectMappers.jsonMapper()
                .valueToTree(claude.sent.get(1)._body())
                .get("messages")
                .get(2)
                .toString();
        assertThat(results)
                .contains("\"is_error\":true")
                .contains("no tool called that")
                .contains("The tool failed");
    }

    @Test
    void theCheckSendsTheAnswerBackOnceThenKeepsWhatsLeft() {
        claude.answer(message("end_turn", "[{\"type\":\"text\",\"text\":\"Draft one\"}]"));
        claude.answer(message("end_turn", "[{\"type\":\"text\",\"text\":\"Draft two\"}]"));
        List<String> resets = new ArrayList<>();

        AgentResult result = agent().run(
                        request(List.of(), (text, refs) -> List.of("still wrong: " + text)), new AgentListener() {
                            @Override
                            public void onReset() {
                                resets.add("reset");
                            }
                        });

        assertThat(result.text()).isEqualTo("Draft two");
        assertThat(result.corrections()).isEqualTo(1);
        assertThat(result.unresolved()).containsExactly("still wrong: Draft two");
        assertThat(resets).hasSize(1);
    }

    @Test
    void aTaskWithNoCorrectionsKeepsItsFirstAnswer() {
        claude.answer(message("end_turn", "[{\"type\":\"text\",\"text\":\"Only draft\"}]"));
        List<String> resets = new ArrayList<>();

        AgentResult result = agent().run(
                        request(List.of(), (text, refs) -> List.of("uncited: " + text), tasks.get(CoachTask.ASK)),
                        new AgentListener() {
                            @Override
                            public void onReset() {
                                resets.add("reset");
                            }
                        });

        assertThat(result.text()).isEqualTo("Only draft");
        assertThat(result.corrections()).isZero();
        assertThat(result.unresolved()).containsExactly("uncited: Only draft");
        assertThat(claude.sent).hasSize(1);
        assertThat(resets).isEmpty();
    }

    @Test
    void aRefusalOnAModelWithoutAServerFallbackCarriesOnOnTheEscalationModel() {
        claude.answer(message("refusal", "[]"));
        claude.answer(message("end_turn", "[{\"type\":\"text\",\"text\":\"Today, briefly.\"}]"));

        // A task put on Haiku, as the operator can (FR-AI-07), with Sonnet to escalate to.
        CoachTaskSettings onHaiku = tasks.get(CoachTask.BRIEFING).onModel("claude-haiku-5-5", "claude-sonnet-5-5");

        AgentResult result = agent().run(request(List.of(), null, onHaiku), AgentListener.NONE);

        assertThat(result.text()).isEqualTo("Today, briefly.");
        assertThat(claude.sent).hasSize(2);
        JsonNodeView first = view(claude.sent.get(0));
        JsonNodeView second = view(claude.sent.get(1));
        // Haiku has no server-side fallback (§6.6), so none is asked for; Sonnet has one.
        assertThat(first.model()).isEqualTo("claude-haiku-5-5");
        assertThat(first.hasFallbacks()).isFalse();
        assertThat(second.model()).isEqualTo("claude-sonnet-5-5");
        assertThat(second.hasFallbacks()).isTrue();
        // The declined turn isn't kept: the second request is the same question again.
        assertThat(second.messages()).isEqualTo(first.messages());
        assertThat(result.transcript()).hasSize(2);
    }

    @Test
    void aRefusalFails() {
        claude.answer(message("refusal", "[]"));

        assertThatThrownBy(() -> agent().run(request(List.of(), null, tasks.get(CoachTask.ASK)), AgentListener.NONE))
                .isInstanceOfSatisfying(
                        CoachAiException.class,
                        e -> assertThat(e.failure()).isEqualTo(CoachAiException.Failure.REFUSED));
        assertThat(recorded)
                .singleElement()
                .satisfies(r -> assertThat(r.outcome().name()).isEqualTo("REFUSED"));
    }

    private CoachAgent agent() {
        CoachToolbox toolbox = PendingToolsAccess.toolbox(List.of(echo(), broken()), tasks, json);
        return new CoachAgent(
                app.relentless.ai.AiGateway.coachOnly(claude),
                recorder,
                toolbox,
                json,
                Clock.fixed(Instant.parse("2026-11-29T00:00:00Z"), ZoneOffset.UTC),
                new app.relentless.ai.ModelCatalogue());
    }

    private record JsonNodeView(String model, boolean hasFallbacks, String messages) {}

    private static JsonNodeView view(MessageCreateParams params) {
        var body = ObjectMappers.jsonMapper().valueToTree(params._body());
        return new JsonNodeView(
                body.get("model").asText(),
                body.has("fallbacks"),
                body.get("messages").toString());
    }

    private AgentRequest request(
            List<CoachTool> tools,
            java.util.function.BiFunction<String, app.relentless.coach.tools.StatRefs, List<String>> check) {
        return request(tools, check, tasks.get(CoachTask.BRIEFING));
    }

    private AgentRequest request(
            List<CoachTool> tools,
            java.util.function.BiFunction<String, app.relentless.coach.tools.StatRefs, List<String>> check,
            CoachTaskSettings settings) {
        return new AgentRequest(
                USER,
                settings,
                List.of(com.anthropic.models.beta.messages.BetaTextBlockParam.builder()
                        .text("system")
                        .build()),
                tools,
                List.of(BetaMessageParam.ofUser("Go")),
                LocalDate.parse("2026-11-29"),
                ZoneId.of("Australia/Sydney"),
                UUID.randomUUID(),
                check);
    }

    private static BetaMessage message(String stop, String content) {
        try {
            return ObjectMappers.jsonMapper()
                    .readValue(
                            "{\"id\":\"m\",\"type\":\"message\",\"role\":\"assistant\",\"model\":\"claude-opus-5-5\",\"content\":"
                                    + content + ",\"stop_reason\":\"" + stop
                                    + "\",\"stop_sequence\":null,\"usage\":{\"input_tokens\":1,\"output_tokens\":1}}",
                            BetaMessage.class);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private CoachTool echo() {
        return tool("echo", call -> ToolResult.ok(json.createObjectNode().put("ok", true)));
    }

    private CoachTool broken() {
        return tool("broken", call -> {
            throw new IllegalStateException("boom");
        });
    }

    private static CoachTool tool(String name, java.util.function.Function<ToolCall, ToolResult> body) {
        return new CoachTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return name;
            }

            @Override
            public Map<String, Object> inputSchema() {
                return Map.of("type", "object", "properties", Map.of(), "required", List.of());
            }

            @Override
            public ToolResult call(ToolCall call) {
                return body.apply(call);
            }
        };
    }

    private static final class Scripted implements ClaudeGateway {
        final Deque<BetaMessage> answers = new ArrayDeque<>();
        final List<MessageCreateParams> sent = new ArrayList<>();

        void answer(BetaMessage message) {
            answers.add(message);
        }

        @Override
        public BetaMessage send(MessageCreateParams params, Duration timeout, Consumer<String> onText) {
            sent.add(params);
            return answers.remove();
        }
    }
}
