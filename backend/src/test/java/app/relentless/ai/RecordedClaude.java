package app.relentless.ai;

import app.relentless.ai.usage.RunSpendCap;
import app.relentless.support.Recordings;
import com.anthropic.client.AnthropicClient;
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
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.core.io.ClassPathResource;

/**
 * Replays recorded Messages API responses instead of calling Claude (SPEC §8.3), and keeps every
 * request so tests can check what was sent. Responses are JSON files under {@code ai/recorded/},
 * in the API's own response format.
 *
 * <p>Each replay notes the fingerprint of the request it answered, and {@code -Drelentless.record}
 * records chosen tests' responses from the real API instead ({@link Recordings}, TEST-STRATEGY §4.3).
 */
public class RecordedClaude implements ClaudeGateway {

    /** A queued response: played from its file, or, for a test being recorded, fetched live and saved there. */
    private record Slot(String name, Map<String, String> values, Message message, RuntimeException failure) {

        Slot(String name, Map<String, String> values, Message message) {
            this(name, values, message, null);
        }
    }

    private final Deque<Slot> responses = new ArrayDeque<>();
    private final List<MessageCreateParams> requests = new ArrayList<>();
    private final Supplier<AnthropicClient> live;
    private final RunSpendCap cap;

    /** Replays only; for tests that build their own. */
    public RecordedClaude() {
        this(null, null);
    }

    /** Replays, or records with this client under this cap when {@code -Drelentless.record} names the test. */
    public RecordedClaude(Supplier<AnthropicClient> live, RunSpendCap cap) {
        this.live = live;
        this.cap = cap;
    }

    /** Queues recorded responses, by file name without {@code .json}, in the order they'll be returned. */
    public synchronized RecordedClaude enqueue(String... names) {
        for (String name : names) {
            enqueue(name, Map.of());
        }
        return this;
    }

    /** Queues one recorded response, replacing {@code {{name}}} placeholders with values known only at run time. */
    public synchronized RecordedClaude enqueue(String name, Map<String, String> values) {
        boolean record = live != null && Recordings.recordingNow();
        responses.add(new Slot(name, values, record ? null : load(name, values)));
        return this;
    }

    /** Queues a call that fails with this, as a dropped or overloaded call to Claude does. */
    public synchronized RecordedClaude enqueueFailure(RuntimeException failure) {
        responses.add(new Slot("failure", Map.of(), null, failure));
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
        Slot slot = responses.removeFirst();
        if (slot.failure() != null) {
            throw slot.failure();
        }
        if (slot.message() != null) {
            Recordings.replayed("ai", slot.name(), params._body());
            return slot.message();
        }
        return record(slot, params);
    }

    /** Asks the real API, and saves its answer as the recording, with run-time values back as placeholders. */
    private Message record(Slot slot, MessageCreateParams params) {
        cap.check();
        Message message = live.get().messages().create(params);
        try {
            String text = ObjectMappers.jsonMapper().writeValueAsString(message);
            for (var value : slot.values().entrySet()) {
                text = text.replace(value.getValue(), "{{" + value.getKey() + "}}");
            }
            Recordings.write("ai", slot.name() + ".json", text);
        } catch (IOException e) {
            throw new IllegalStateException("Can't save recording " + slot.name(), e);
        }
        Recordings.recorded("ai", slot.name(), params._body());
        return message;
    }

    static Message load(String name) {
        return load(name, Map.of());
    }

    static Message load(String name, Map<String, String> values) {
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
