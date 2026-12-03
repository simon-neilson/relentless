package app.relentless.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.RedactedThinkingBlockParam;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlockParam;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

/** The one way AI is called (SPEC §4.24): a person's own AI answers in the app's own form, and Claude never sees what it kept. */
class AiGatewayTest {

    private static final AiCall CALL = new AiCall(UUID.randomUUID(), "assistant");

    /** A translated answer, as the own AI router writes it. */
    private static final String OWN_ANSWER = """
            {"id": "msg_own_1", "type": "message", "role": "assistant", "model": "own:openai/gpt-test",
             "content": [
               {"type": "redacted_thinking", "data": "relentless-own:openai:reasoning:e30"},
               {"type": "text", "text": "Checking."},
               {"type": "tool_use", "id": "call_9", "name": "get_day", "input": {"date": "2026-12-02"}}
             ],
             "stop_reason": "tool_use", "stop_sequence": null,
             "usage": {"input_tokens": 200, "output_tokens": 50, "cache_read_input_tokens": 800,
                       "cache_creation_input_tokens": 0}}
            """;

    @Test
    void anOwnAnswerReadsAsAMessageAndABetaMessage() {
        AiGateway gateway = new AiGateway(none(), none(), of(new Answering(OWN_ANSWER)));
        Message message = gateway.create(CALL, params(List.of()), Duration.ofSeconds(5));
        assertThat(message.stopReason()).contains(StopReason.TOOL_USE);
        assertThat(message.model().asString()).isEqualTo("own:openai/gpt-test");
        assertThat(message.usage().inputTokens()).isEqualTo(200);
        assertThat(message.content().get(2).toolUse().orElseThrow().name()).isEqualTo("get_day");
        assertThat(message.content().get(0).isRedactedThinking()).isTrue();

        BetaMessage beta = gateway.send(
                CALL,
                com.anthropic.models.beta.messages.MessageCreateParams.builder()
                        .model("claude-sonnet-5-5")
                        .maxTokens(100)
                        .addUserMessage("Hi")
                        .build(),
                Duration.ofSeconds(5),
                text -> {});
        assertThat(beta.content().get(1).text().orElseThrow().text()).isEqualTo("Checking.");
    }

    @Test
    void claudeNeverSeesWhatAnotherAiKeptToItself() {
        Recording claude = new Recording();
        AiGateway gateway = new AiGateway(of(claude), none(), of(new Answering(null)));
        gateway.create(
                CALL,
                params(List.of(
                        ContentBlockParam.ofRedactedThinking(RedactedThinkingBlockParam.builder()
                                .data("relentless-own:openai:reasoning:e30")
                                .build()),
                        ContentBlockParam.ofRedactedThinking(RedactedThinkingBlockParam.builder()
                                .data("claudes-own-redacted-thinking")
                                .build()),
                        ContentBlockParam.ofText(
                                TextBlockParam.builder().text("Checking.").build()))),
                Duration.ofSeconds(5));

        String sent = claude.sent.getFirst()._body().toString();
        assertThat(sent).doesNotContain("relentless-own:").contains("claudes-own-redacted-thinking");
        assertThat(sent).contains("Checking.");
    }

    private static MessageCreateParams params(List<ContentBlockParam> assistant) {
        MessageCreateParams.Builder builder = MessageCreateParams.builder()
                .model("claude-haiku-5-5")
                .maxTokens(100)
                .addUserMessage("How was yesterday?");
        if (!assistant.isEmpty()) {
            builder.addMessage(MessageParam.ofAssistantOfContentBlockParams(assistant));
            builder.addUserMessage("Go on");
        }
        return builder.build();
    }

    private record Answering(String json) implements PersonalAi {
        @Override
        public Optional<String> answer(
                AiCall call, String request, Map<String, String> headers, Duration timeout, Consumer<String> onText) {
            return Optional.ofNullable(json);
        }

        @Override
        public boolean connected(UUID userId) {
            return json != null;
        }
    }

    private static final class Recording implements ClaudeGateway {
        final List<MessageCreateParams> sent = new ArrayList<>();

        @Override
        public Message create(MessageCreateParams params, Duration timeout) {
            sent.add(params);
            return com.anthropic.core.ObjectMappers.jsonMapper()
                    .convertValue(
                            com.anthropic.core.ObjectMappers.jsonMapper()
                                    .createObjectNode()
                                    .put("id", "msg_1")
                                    .put("type", "message")
                                    .put("role", "assistant")
                                    .put("model", "claude-haiku-5-5")
                                    .put("stop_reason", "end_turn")
                                    .putNull("stop_sequence")
                                    .<com.fasterxml.jackson.databind.node.ObjectNode>set(
                                            "content",
                                            com.anthropic.core.ObjectMappers.jsonMapper()
                                                    .createArrayNode())
                                    .set(
                                            "usage",
                                            com.anthropic.core.ObjectMappers.jsonMapper()
                                                    .createObjectNode()
                                                    .put("input_tokens", 1)
                                                    .put("output_tokens", 1)),
                            Message.class);
        }
    }

    private static <T> ObjectProvider<T> of(T value) {
        return new ObjectProvider<>() {
            @Override
            public T getObject() {
                return value;
            }

            @Override
            public T getIfAvailable() {
                return value;
            }
        };
    }

    private static <T> ObjectProvider<T> none() {
        return of(null);
    }
}
