package app.relentless.coach.agent;

import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.MessageCreateParams;
import java.time.Duration;
import java.util.function.Consumer;

/**
 * Sends one request to Claude and returns the whole answer, passing text on as it streams.
 *
 * <p>In tests a recording stands in for it, so no test calls Claude (SPEC §8.3). It's the coach's
 * own, on the beta Messages API, beside the AI core's {@code ai.ClaudeGateway}; see {@link CoachAgent}.
 */
public interface ClaudeGateway {

    /**
     * @param timeout how long the request may take in all
     * @param onText receives each piece of answer text as it arrives
     */
    BetaMessage send(MessageCreateParams params, Duration timeout, Consumer<String> onText);
}
