package app.relentless.engagement;

import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The function of the request this thread is handling, if any (FR-ADM-09), so an AI call made while
 * handling it is recorded against what the person was using. Set and cleared by {@link
 * UsageCounter}. It isn't inherited: a call on another thread falls back to its agent's function.
 */
public final class CurrentFunction {

    private static final ThreadLocal<@Nullable String> CURRENT = new ThreadLocal<>();

    private CurrentFunction() {}

    public static Optional<String> get() {
        return Optional.ofNullable(CURRENT.get());
    }

    static void set(String function) {
        CURRENT.set(function);
    }

    static void clear() {
        CURRENT.remove();
    }
}
