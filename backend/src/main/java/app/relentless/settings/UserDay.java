package app.relentless.settings;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.engine.DayRules;
import app.relentless.user.AppUserRepository;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The person's day, as the rest of the app counts it (SPEC §5.1): a date in their timezone that runs
 * until {@code day.cutoffHour}, so at 1 AM it's still yesterday. Anything on the server that asks
 * "what's today" or "which day was this" for a person goes through here, so a goal retired, a check
 * raised or a money month read just after midnight lands on the same day the person's log does.
 */
@Component
public class UserDay {

    private static final String CUTOFF = "day.cutoffHour";

    private final AppUserRepository users;
    private final SettingsService settings;
    private final RowLevelSecurity rowLevelSecurity;
    private final Clock clock;

    UserDay(AppUserRepository users, SettingsService settings, RowLevelSecurity rowLevelSecurity, Clock clock) {
        this.users = users;
        this.settings = settings;
        this.rowLevelSecurity = rowLevelSecurity;
        this.clock = clock;
    }

    /** Today, for callers already inside a transaction bound to the user (or to a share of theirs). */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public LocalDate todayBound(UUID userId) {
        return DayRules.today(clock.instant(), zone(userId), cutoffHour(userId));
    }

    /** The day a moment belongs to, for callers already inside a transaction bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public LocalDate dayOfBound(UUID userId, Instant at) {
        return DayRules.dayOf(at, zone(userId), cutoffHour(userId));
    }

    /**
     * Today, for callers outside a transaction, such as a controller. It reads in a transaction of
     * its own, so it never rebinds one that's already open.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public LocalDate today(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return DayRules.today(clock.instant(), zone(userId), cutoffHour(userId));
    }

    private ZoneId zone(UUID userId) {
        return users.findById(userId)
                .map(user -> {
                    try {
                        return ZoneId.of(user.getTimezone());
                    } catch (DateTimeException e) {
                        return (ZoneId) ZoneOffset.UTC;
                    }
                })
                .orElse(ZoneOffset.UTC);
    }

    private int cutoffHour(UUID userId) {
        return settings.value(userId, CUTOFF).asInt();
    }
}
