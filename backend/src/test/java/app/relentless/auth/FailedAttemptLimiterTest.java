package app.relentless.auth;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class FailedAttemptLimiterTest {

    private final AtomicLong nanos = new AtomicLong();
    private final FailedAttemptLimiter limiter =
            new FailedAttemptLimiter(new AuthProperties.RateLimitSettings(Duration.ofMinutes(15), 3, 5), nanos::get);

    @Test
    void blocksAnAccountAfterTooManyFailures() {
        for (int i = 0; i < 3; i++) {
            limiter.checkAllowed("a@example.com", "10.0.0.1");
            limiter.recordFailure("a@example.com", "10.0.0.1");
        }

        assertThatThrownBy(() -> limiter.checkAllowed("a@example.com", "10.0.0.2"))
                .isInstanceOf(TooManyAttemptsException.class);
        assertThatCode(() -> limiter.checkAllowed("b@example.com", "10.0.0.2")).doesNotThrowAnyException();
    }

    @Test
    void blocksAnAddressAfterTooManyFailuresAcrossAccounts() {
        for (int i = 0; i < 5; i++) {
            limiter.recordFailure("user" + i + "@example.com", "10.0.0.9");
        }

        assertThatThrownBy(() -> limiter.checkAllowed("new@example.com", "10.0.0.9"))
                .isInstanceOf(TooManyAttemptsException.class);
        assertThatThrownBy(() -> limiter.checkAllowed(null, "10.0.0.9")).isInstanceOf(TooManyAttemptsException.class);
    }

    @Test
    void unblocksOnceTheWindowHasPassed() {
        for (int i = 0; i < 3; i++) {
            limiter.recordFailure("a@example.com", "10.0.0.1");
        }

        nanos.addAndGet(Duration.ofMinutes(16).toNanos());

        assertThatCode(() -> limiter.checkAllowed("a@example.com", "10.0.0.1")).doesNotThrowAnyException();
    }

    @Test
    void aSuccessfulSignInClearsTheAccountsFailures() {
        limiter.recordFailure("a@example.com", "10.0.0.1");
        limiter.recordFailure("a@example.com", "10.0.0.1");
        limiter.recordSuccess("a@example.com");
        limiter.recordFailure("a@example.com", "10.0.0.1");

        assertThatCode(() -> limiter.checkAllowed("a@example.com", "10.0.0.1")).doesNotThrowAnyException();
    }
}
