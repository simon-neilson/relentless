package app.relentless.coach.agent;

import app.relentless.ai.usage.RunSpendCap;
import com.anthropic.client.AnthropicClient;
import com.anthropic.core.RequestOptions;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.helpers.BetaMessageAccumulator;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaRawMessageStreamEvent;
import com.anthropic.models.beta.messages.MessageCreateParams;
import java.time.Duration;
import java.util.function.Consumer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Calls Claude with streaming (SPEC §6.6), so coach text reaches the app as it's written and long
 * answers don't hit HTTP timeouts. The client is created on first use.
 */
@Component
// Not when Claude is simulated (TEST-STRATEGY §4.2): then SimulatedClaude answers instead.
@ConditionalOnProperty(prefix = "relentless.ai", name = "gateway", havingValue = "anthropic", matchIfMissing = true)
class StreamingClaudeGateway implements ClaudeGateway {

    private final ObjectProvider<AnthropicClient> client;
    private final RunSpendCap cap;

    StreamingClaudeGateway(ObjectProvider<AnthropicClient> client, RunSpendCap cap) {
        this.client = client;
        this.cap = cap;
    }

    @Override
    public BetaMessage send(MessageCreateParams params, Duration timeout, Consumer<String> onText) {
        cap.check();
        RequestOptions options = RequestOptions.builder().timeout(timeout).build();
        BetaMessageAccumulator accumulator = BetaMessageAccumulator.create();
        try (StreamResponse<BetaRawMessageStreamEvent> stream =
                client.getObject().beta().messages().createStreaming(params, options)) {
            stream.stream().forEach(event -> {
                accumulator.accumulate(event);
                event.contentBlockDelta()
                        .flatMap(delta -> delta.delta().text())
                        .ifPresent(text -> onText.accept(text.text()));
            });
        }
        return accumulator.message();
    }
}
