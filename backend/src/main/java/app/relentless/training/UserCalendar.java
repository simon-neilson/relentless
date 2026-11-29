package app.relentless.training;

import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The user's own calendar: their timezone and week start (SPEC §5.1). */
@Component
class UserCalendar {

    private final AppUserRepository users;
    private final Clock clock;

    UserCalendar(AppUserRepository users, Clock clock) {
        this.users = users;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    ZoneId zone(UUID userId) {
        return users.findById(userId).map(AppUser::getTimezone).map(ZoneId::of).orElse(ZoneId.of("UTC"));
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    DayOfWeek weekStart(UUID userId) {
        return users.findById(userId).map(AppUser::getWeekStart).orElse(DayOfWeek.MONDAY);
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    LocalDate today(UUID userId) {
        return LocalDate.ofInstant(clock.instant(), zone(userId));
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    LocalDate dateOf(UUID userId, Instant at) {
        return LocalDate.ofInstant(at, zone(userId));
    }
}
