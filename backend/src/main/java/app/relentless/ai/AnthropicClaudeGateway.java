package app.relentless.ai;

import app.relentless.ai.usage.RunSpendCap;
import com.anthropic.client.AnthropicClient;
import com.anthropic.core.RequestOptions;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.helpers.MessageAccumulator;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.RawMessageStreamEvent;
import java.time.Duration;
import java.util.function.Consumer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Calls Claude through the official SDK. The client retries rate-limit and server errors with
 * backoff itself (§6.6); the client is created lazily, on the first call.
 */
@Component
// Not when Claude is simulated (TEST-STRATEGY §4.2): then SimulatedClaude answers instead.
@ConditionalOnProperty(prefix = "relentless.ai", name = "gateway", havingValue = "anthropic", matchIfMissing = true)
class AnthropicClaudeGateway implements ClaudeGateway {

    private final ObjectProvider<AnthropicClient> client;
    private final RunSpendCap cap;

    AnthropicClaudeGateway(ObjectProvider<AnthropicClient> client, RunSpendCap cap) {
        this.client = client;
        this.cap = cap;
    }

    @Override
    public Message create(MessageCreateParams params, Duration timeout) {
        cap.check();
        return client.getObject()
                .messages()
                .create(params, RequestOptions.builder().timeout(timeout).build());
    }

    @Override
    public Message stream(MessageCreateParams params, Duration timeout, Consumer<String> onText) {
        cap.check();
        MessageAccumulator accumulator = MessageAccumulator.create();
        try (StreamResponse<RawMessageStreamEvent> events = client.getObject()
                .messages()
                .createStreaming(
                        params, RequestOptions.builder().timeout(timeout).build())) {
            events.stream()
                    .map(accumulator::accumulate)
                    .flatMap(event -> event.contentBlockDelta().stream())
                    .flatMap(delta -> delta.delta().text().stream())
                    .forEach(text -> onText.accept(text.text()));
        }
        return accumulator.message();
    }
}
