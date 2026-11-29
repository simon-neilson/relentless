package app.relentless.ai;

import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.TextBlock;
import java.time.Duration;
import java.util.function.Consumer;

/**
 * The one way the app calls the Messages API. Tests replace it with recorded responses, so CI
 * never calls Claude (SPEC §8.3).
 */
public interface ClaudeGateway {

    Message create(MessageCreateParams params, Duration timeout);

    /**
     * As {@link #create}, streamed: each piece of text goes to {@code onText} as it's written. The
     * default sends each text block whole once the message is complete, as recorded responses do.
     */
    default Message stream(MessageCreateParams params, Duration timeout, Consumer<String> onText) {
        Message message = create(params, timeout);
        message.content().stream()
                .flatMap(block -> block.text().stream())
                .map(TextBlock::text)
                .filter(text -> !text.isEmpty())
                .forEach(onText);
        return message;
    }
}
