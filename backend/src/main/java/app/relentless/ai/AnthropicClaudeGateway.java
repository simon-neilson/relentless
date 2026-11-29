package app.relentless.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.RequestOptions;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Calls Claude through the official SDK. The client retries rate-limit and server errors with
 * backoff itself (§6.6); the client is created lazily, on the first call.
 */
@Component
class AnthropicClaudeGateway implements ClaudeGateway {

    private final ObjectProvider<AnthropicClient> client;

    AnthropicClaudeGateway(ObjectProvider<AnthropicClient> client) {
        this.client = client;
    }

    @Override
    public Message create(MessageCreateParams params, Duration timeout) {
        return client.getObject()
                .messages()
                .create(params, RequestOptions.builder().timeout(timeout).build());
    }
}
