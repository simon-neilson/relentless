package app.relentless.support;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * The app's clock in integration tests: the real time, unless a test pins it to a moment. Pinning
 * lets a test stand in the hour after midnight, before the person's day ends (SPEC §5.1), whenever
 * it runs. {@link IntegrationTest} lets go of it after every test.
 *
 * <p>Pin it near the real time: rows the database dates itself ({@code now()}) still follow the real
 * clock.
 */
public final class TestClock extends Clock {

    private final AtomicReference<@Nullable Instant> pinned;
    private final ZoneId zone;

    public TestClock() {
        this(new AtomicReference<>(), ZoneOffset.UTC);
    }

    private TestClock(AtomicReference<@Nullable Instant> pinned, ZoneId zone) {
        this.pinned = pinned;
        this.zone = zone;
    }

    /** Stops the clock at this moment until {@link #release}. */
    public void pin(Instant at) {
        pinned.set(at);
    }

    /** Back to the real time. */
    public void release() {
        pinned.set(null);
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    /** The same clock seen from another zone: pinning one pins both. */
    @Override
    public Clock withZone(ZoneId other) {
        return new TestClock(pinned, other);
    }

    @Override
    public Instant instant() {
        Instant at = pinned.get();
        return at == null ? Instant.now() : at;
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class Config {

        @Bean
        @Primary
        TestClock testClock() {
            return new TestClock();
        }
    }
}
