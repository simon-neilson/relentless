package app.relentless.coach.support;

import app.relentless.coach.agent.ClaudeGateway;
import com.anthropic.core.ObjectMappers;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.MessageCreateParams;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Plays back recorded Claude responses instead of calling Claude (SPEC §8.3), and keeps every
 * request it was sent so tests can check them.
 *
 * <p>A recording is a folder under {@code src/test/resources/coach/recorded/}, holding one Messages
 * API response per round as {@code 01.json}, {@code 02.json} and so on. Text is streamed back in
 * small pieces, as Claude's would be.
 */
public class RecordedClaudeGateway implements ClaudeGateway {

    private final Deque<BetaMessage> queued = new ArrayDeque<>();
    private final List<MessageCreateParams> requests = new ArrayList<>();

    /** Queues a recording's responses, to be played in order. */
    public synchronized RecordedClaudeGateway play(String recording) {
        try {
            Resource[] rounds = new PathMatchingResourcePatternResolver()
                    .getResources("classpath:coach/recorded/" + recording + "/*.json");
            if (rounds.length == 0) {
                throw new IllegalArgumentException("No recording called " + recording);
            }
            Arrays.sort(rounds, Comparator.comparing(Resource::getFilename));
            for (Resource round : rounds) {
                try (InputStream in = round.getInputStream()) {
                    queued.add(ObjectMappers.jsonMapper().readValue(in, BetaMessage.class));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return this;
    }

    private java.util.function.Supplier<RuntimeException> whenEmpty;

    /**
     * Answers every call with nothing left to play by throwing this, as Claude does when it can't be
     * reached, instead of failing the test. For sweeps that call every endpoint.
     */
    public synchronized RecordedClaudeGateway whenEmpty(java.util.function.Supplier<RuntimeException> failure) {
        this.whenEmpty = failure;
        return this;
    }

    /** Forgets queued responses and past requests. */
    public synchronized void reset() {
        queued.clear();
        requests.clear();
        whenEmpty = null;
    }

    public synchronized List<MessageCreateParams> requests() {
        return List.copyOf(requests);
    }

    public synchronized int remaining() {
        return queued.size();
    }

    @Override
    public BetaMessage send(MessageCreateParams params, Duration timeout, Consumer<String> onText) {
        BetaMessage next;
        java.util.function.Supplier<RuntimeException> failure;
        synchronized (this) {
            requests.add(params);
            next = queued.poll();
            failure = whenEmpty;
        }
        if (next == null && failure != null) {
            throw failure.get();
        }
        if (next == null) {
            throw new AssertionError("The coach called Claude, but no recorded response was left to play");
        }
        next.content()
                .forEach(block -> block.text().ifPresent(text -> {
                    String all = text.text();
                    for (int i = 0; i < all.length(); i += 24) {
                        onText.accept(all.substring(i, Math.min(all.length(), i + 24)));
                    }
                }));
        return next;
    }
}
