package app.relentless.ai;

import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import java.time.Duration;

/**
 * The one way the app calls the Messages API. Tests replace it with recorded responses, so CI
 * never calls Claude (SPEC §8.3).
 */
public interface ClaudeGateway {

    Message create(MessageCreateParams params, Duration timeout);
}
