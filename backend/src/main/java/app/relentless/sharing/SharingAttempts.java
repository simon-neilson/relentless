package app.relentless.sharing;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;

/**
 * Limits wrong codes per account, so codes can't be guessed (SPEC FR-SHR-02): ten an hour. Sign-up
 * attempts with a code go through the sign-in limiter, by address.
 */
@Component
class SharingAttempts {

    static final int MAX_FAILURES = 10;

    private final Cache<UUID, AtomicInteger> failures = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofHours(1))
            .maximumSize(10_000)
            .build();

    void check(UUID userId) {
        AtomicInteger count = failures.getIfPresent(userId);
        if (count != null && count.get() >= MAX_FAILURES) {
            throw ShareService.problem(
                    org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,
                    "Too many codes that didn't work. Try again in an hour.");
        }
    }

    void failed(UUID userId) {
        failures.get(userId, id -> new AtomicInteger()).incrementAndGet();
    }
}
