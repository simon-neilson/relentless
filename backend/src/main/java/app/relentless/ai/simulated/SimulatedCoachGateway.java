package app.relentless.ai.simulated;

import app.relentless.coach.agent.ClaudeGateway;
import com.anthropic.core.ObjectMappers;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.fasterxml.jackson.core.JsonProcessingException;
import java.time.Duration;
import java.util.function.Consumer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** The coach's streamed calls, answered by {@link SimulatedClaude}. */
@Component
@ConditionalOnProperty(prefix = "relentless.ai", name = "gateway", havingValue = "simulated")
class SimulatedCoachGateway implements ClaudeGateway {

    private final SimulatedClaude claude;

    SimulatedCoachGateway(SimulatedClaude claude) {
        this.claude = claude;
    }

    @Override
    public BetaMessage send(MessageCreateParams params, Duration timeout, Consumer<String> onText) {
        try {
            return ObjectMappers.jsonMapper().readValue(claude.respond(params._body(), onText), BetaMessage.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
