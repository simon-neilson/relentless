package app.relentless.ai;

import com.anthropic.core.ObjectMappers;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.springframework.core.io.ClassPathResource;

/**
 * Replays recorded Messages API responses instead of calling Claude (SPEC §8.3), and keeps every
 * request so tests can check what was sent. Responses are JSON files under {@code ai/recorded/},
 * in the API's own response format.
 */
public class RecordedClaude implements ClaudeGateway {

    private final Deque<Message> responses = new ArrayDeque<>();
    private final List<MessageCreateParams> requests = new ArrayList<>();

    /** Queues recorded responses, by file name without {@code .json}, in the order they'll be returned. */
    public synchronized RecordedClaude enqueue(String... names) {
        for (String name : names) {
            responses.add(load(name));
        }
        return this;
    }

    /** Queues one recorded response, replacing {@code {{name}}} placeholders with values known only at run time. */
    public synchronized RecordedClaude enqueue(String name, java.util.Map<String, String> values) {
        responses.add(load(name, values));
        return this;
    }

    public synchronized List<MessageCreateParams> requests() {
        return List.copyOf(requests);
    }

    private java.util.function.Supplier<RuntimeException> whenEmpty;

    /**
     * Answers every call with nothing left to play by throwing this, as Claude does when it can't be
     * reached, instead of failing the test. For sweeps that call every endpoint.
     */
    public synchronized RecordedClaude whenEmpty(java.util.function.Supplier<RuntimeException> failure) {
        this.whenEmpty = failure;
        return this;
    }

    public synchronized void reset() {
        responses.clear();
        requests.clear();
        whenEmpty = null;
    }

    @Override
    public synchronized Message create(MessageCreateParams params, Duration timeout) {
        requests.add(params);
        if (responses.isEmpty() && whenEmpty != null) {
            throw whenEmpty.get();
        }
        if (responses.isEmpty()) {
            throw new AssertionError("No recorded response left for request " + requests.size());
        }
        return responses.removeFirst();
    }

    static Message load(String name) {
        return load(name, java.util.Map.of());
    }

    static Message load(String name, java.util.Map<String, String> values) {
        try (InputStream in = new ClassPathResource("ai/recorded/" + name + ".json").getInputStream()) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            for (var value : values.entrySet()) {
                text = text.replace("{{" + value.getKey() + "}}", value.getValue());
            }
            return ObjectMappers.jsonMapper().readValue(text, Message.class);
        } catch (IOException e) {
            throw new IllegalStateException("Can't read recorded response " + name, e);
        }
    }
}
