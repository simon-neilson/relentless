package app.relentless.context.ai;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stands in for Claude in every test, so no test calls the API (SPEC §8.3). A test queues the
 * answers a user's calls should get, in order, and can look at the requests that were made.
 * Answers and requests are kept per user, so tests don't see each other's.
 */
public class ScriptedContextModel implements ContextModel {

    private final JsonMapper json;
    private final Map<UUID, Deque<Function<Request, JsonNode>>> answers = new ConcurrentHashMap<>();
    private final Map<UUID, List<Request>> requests = new ConcurrentHashMap<>();

    ScriptedContextModel(JsonMapper json) {
        this.json = json;
    }

    /** Queues the next answer for this user's calls, as JSON text. */
    public void answer(UUID userId, String jsonText) {
        JsonNode node = json.readTree(jsonText);
        answer(userId, request -> node);
    }

    /** Queues an answer worked out from the request, or a failure thrown from it. */
    public void answer(UUID userId, Function<Request, JsonNode> answer) {
        answers.computeIfAbsent(userId, id -> new ArrayDeque<>()).add(answer);
    }

    private volatile java.util.function.Supplier<RuntimeException> whenEmpty;

    /**
     * Answers every call with nothing queued by throwing this, as when Claude can't be reached,
     * instead of failing the test. For sweeps that call every endpoint; null turns it off.
     */
    public void whenEmpty(java.util.function.Supplier<RuntimeException> failure) {
        this.whenEmpty = failure;
    }

    /** Every request this user's calls made, oldest first. */
    public List<Request> requests(UUID userId) {
        return List.copyOf(requests.getOrDefault(userId, List.of()));
    }

    public Request lastRequest(UUID userId) {
        return requests(userId).getLast();
    }

    @Override
    public synchronized JsonNode generate(Request request) {
        requests.computeIfAbsent(request.userId(), id -> new ArrayList<>()).add(request);
        Deque<Function<Request, JsonNode>> queued = answers.get(request.userId());
        if ((queued == null || queued.isEmpty()) && whenEmpty != null) {
            throw whenEmpty.get();
        }
        if (queued == null || queued.isEmpty()) {
            throw new AssertionError("No scripted answer for a " + request.task() + " call");
        }
        return queued.poll().apply(request);
    }
}
