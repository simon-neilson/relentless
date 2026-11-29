package app.relentless.context;

import app.relentless.user.AppUserRepository;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Today's date where the user is, for dated context: when a goal date has passed or an event has ended. */
@Component
public class UserToday {

    private final AppUserRepository users;
    private final Clock clock;

    UserToday(AppUserRepository users, Clock clock) {
        this.users = users;
        this.clock = clock;
    }

    /** For callers already inside a transaction bound to the user. */
    public LocalDate dateBound(UUID userId) {
        ZoneId zone = users.findById(userId)
                .map(user -> {
                    try {
                        return ZoneId.of(user.getTimezone());
                    } catch (DateTimeException e) {
                        return (ZoneId) ZoneOffset.UTC;
                    }
                })
                .orElse(ZoneOffset.UTC);
        return LocalDate.now(clock.withZone(zone));
    }
}
