package app.relentless.common.crypto;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.SecretKey;

/**
 * What a request brought to unlock a Private account's data key, and the key once unlocked (SPEC
 * FR-KEY-04, ADR 0011 decision 4). It lives only as long as the request and the work it started:
 * nothing here is stored, cached between requests or logged.
 *
 * <p>Work a request hands to another thread, such as a coach reply streamed in the background,
 * takes it along with {@link #carry(Runnable)}.
 */
public final class KeyUnlock {

    /**
     * A copy's id and the secret that opens it, from the {@code X-Relentless-Key} header.
     *
     * @param sessionId the session the request was signed in with, so a device's copy opens only
     *     for that device's session
     */
    record Presented(UUID copyId, byte[] secret, UUID sessionId) {

        @Override
        public String toString() {
            return "Presented[copyId=" + copyId + ", secret=***, sessionId=" + sessionId + "]";
        }
    }

    private static final class State {
        private final Presented presented;
        private final Map<UUID, SecretKey> unlocked = new ConcurrentHashMap<>();

        private State(Presented presented) {
            this.presented = presented;
        }
    }

    private static final ThreadLocal<State> CURRENT = new ThreadLocal<>();

    private KeyUnlock() {}

    /** Starts a request's scope. {@code presented} is null when the request brought no key. */
    static void begin(Presented presented) {
        CURRENT.set(new State(presented));
    }

    /** Ends it. The thread keeps nothing; work the request started keeps its own reference until done. */
    static void end() {
        CURRENT.remove();
    }

    static Presented presented() {
        State state = CURRENT.get();
        return state == null ? null : state.presented;
    }

    static SecretKey unlocked(UUID userId) {
        State state = CURRENT.get();
        return state == null ? null : state.unlocked.get(userId);
    }

    static void remember(UUID userId, SecretKey key) {
        State state = CURRENT.get();
        if (state != null) {
            state.unlocked.put(userId, key);
        }
    }

    /** {@code task}, run with this request's key, for handing to another thread. */
    public static Runnable carry(Runnable task) {
        State captured = CURRENT.get();
        return () -> {
            State previous = CURRENT.get();
            CURRENT.set(captured);
            try {
                task.run();
            } finally {
                restore(previous);
            }
        };
    }

    /** {@code task}, run with this request's key, for handing to another thread. */
    public static <T> Callable<T> carry(Callable<T> task) {
        State captured = CURRENT.get();
        return () -> {
            State previous = CURRENT.get();
            CURRENT.set(captured);
            try {
                return task.call();
            } finally {
                restore(previous);
            }
        };
    }

    private static void restore(State previous) {
        if (previous == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(previous);
        }
    }
}
