package app.relentless.auth;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Rate-limits failed sign-ins and registrations (SPEC §9.3), per account and per client address.
 *
 * <p>Failures are counted for a window that restarts with each new failure. Once a key reaches its
 * limit, attempts are refused until the window passes, without checking the password. Counts are
 * held in memory on each instance; with at most two instances, and Argon2 making every guess slow,
 * that is enough for now.
 */
@Component
class FailedAttemptLimiter {

    private final Cache<String, Integer> accountFailures;
    private final Cache<String, Integer> addressFailures;
    private final AuthProperties.RateLimitSettings settings;

    @Autowired
    FailedAttemptLimiter(AuthProperties properties) {
        this(properties.rateLimit(), Ticker.systemTicker());
    }

    FailedAttemptLimiter(AuthProperties.RateLimitSettings settings, Ticker ticker) {
        this.settings = settings;
        this.accountFailures = newCache(settings.window(), ticker);
        this.addressFailures = newCache(settings.window(), ticker);
    }

    /** @throws TooManyAttemptsException if the account or the address has too many recent failures */
    void checkAllowed(@Nullable String account, String address) {
        if (failures(accountFailures, account) >= settings.maxFailuresPerAccount()
                || failures(addressFailures, address) >= settings.maxFailuresPerAddress()) {
            throw new TooManyAttemptsException(settings.window());
        }
    }

    void recordFailure(@Nullable String account, String address) {
        if (account != null) {
            accountFailures.asMap().merge(account, 1, Integer::sum);
        }
        addressFailures.asMap().merge(address, 1, Integer::sum);
    }

    void recordSuccess(String account) {
        accountFailures.invalidate(account);
    }

    private static int failures(Cache<String, Integer> cache, @Nullable String key) {
        if (key == null) {
            return 0;
        }
        Integer count = cache.getIfPresent(key);
        return count == null ? 0 : count;
    }

    private static Cache<String, Integer> newCache(Duration window, Ticker ticker) {
        return Caffeine.newBuilder()
                .expireAfterWrite(window)
                .maximumSize(100_000)
                .ticker(ticker)
                .build();
    }
}
