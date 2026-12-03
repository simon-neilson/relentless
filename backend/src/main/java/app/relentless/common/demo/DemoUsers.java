package app.relentless.common.demo;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Whether an account is a demo account (SPEC FR-ACC-12): a shared account of made-up data that
 * anyone can open from the sign-in screen.
 *
 * <p>An account is a demo account from the moment it's made, and never becomes one or stops being
 * one, so the answer is kept once known. The lookup runs through a narrow {@code security definer}
 * function, so it works before row-level security is bound and while Hibernate is flushing.
 */
@Component
public class DemoUsers {

    private final JdbcTemplate jdbc;
    private final Cache<UUID, Boolean> known =
            Caffeine.newBuilder().maximumSize(10_000).build();

    public DemoUsers(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Whether the account is a demo account; false for an account that doesn't exist. */
    public boolean isDemo(UUID userId) {
        Boolean cached = known.getIfPresent(userId);
        if (cached != null) {
            return cached;
        }
        Boolean demo = jdbc.queryForObject("select app.auth_user_is_demo(?)", Boolean.class, userId);
        if (demo == null) {
            // No such account yet: don't remember, it may be about to be made.
            return false;
        }
        known.put(userId, demo);
        return demo;
    }

    /** What every demo account together has spent on AI since a time, in A$ (the demo AI cap). */
    public BigDecimal aiSpendSince(Instant from) {
        BigDecimal spent = jdbc.queryForObject(
                "select app.demo_ai_spend_since(?)", BigDecimal.class, java.sql.Timestamp.from(from));
        return spent == null ? BigDecimal.ZERO : spent;
    }

    /** Remembers a demo account just made, before its row is visible to other connections. */
    public void madeDemo(UUID userId) {
        known.put(userId, true);
    }
}
