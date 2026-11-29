package app.relentless.coach.agent;

import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.MessageCreateParams;
import java.time.Duration;
import java.util.function.Consumer;

/**
 * Sends one request to Claude and returns the whole answer, passing text on as it streams.
 *
 * <p>In tests a recording stands in for it, so no test calls Claude (SPEC §8.3).
 */
// INTEGRATION(M4): goes with CoachAgent when coaching moves onto M4's AgentLoop.
public interface ClaudeGateway {

    /**
     * @param timeout how long the request may take in all
     * @param onText receives each piece of answer text as it arrives
     */
    BetaMessage send(MessageCreateParams params, Duration timeout, Consumer<String> onText);
}
