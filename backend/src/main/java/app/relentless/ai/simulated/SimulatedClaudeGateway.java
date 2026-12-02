package app.relentless.ai.simulated;

import app.relentless.ai.ClaudeGateway;
import com.anthropic.core.ObjectMappers;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.fasterxml.jackson.core.JsonProcessingException;
import java.time.Duration;
import java.util.function.Consumer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** The app's Messages API calls, answered by {@link SimulatedClaude}. */
@Component
@ConditionalOnProperty(prefix = "relentless.ai", name = "gateway", havingValue = "simulated")
class SimulatedClaudeGateway implements ClaudeGateway {

    private final SimulatedClaude claude;

    SimulatedClaudeGateway(SimulatedClaude claude) {
        this.claude = claude;
    }

    @Override
    public Message create(MessageCreateParams params, Duration timeout) {
        return stream(params, timeout, text -> {});
    }

    @Override
    public Message stream(MessageCreateParams params, Duration timeout, Consumer<String> onText) {
        try {
            return ObjectMappers.jsonMapper().readValue(claude.respond(params._body(), onText), Message.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
