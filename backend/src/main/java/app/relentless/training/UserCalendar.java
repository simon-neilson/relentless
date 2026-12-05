package app.relentless.training;

import app.relentless.settings.UserDay;
import app.relentless.user.AppUser;
import app.relentless.user.AppUserRepository;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The user's own calendar: their timezone, week start and day (SPEC §5.1). */
@Component
class UserCalendar {

    private final AppUserRepository users;
    private final UserDay days;

    UserCalendar(AppUserRepository users, UserDay days) {
        this.users = users;
        this.days = days;
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    ZoneId zone(UUID userId) {
        return users.findById(userId).map(AppUser::getTimezone).map(ZoneId::of).orElse(ZoneId.of("UTC"));
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    DayOfWeek weekStart(UUID userId) {
        return users.findById(userId).map(AppUser::getWeekStart).orElse(DayOfWeek.MONDAY);
    }

    /** Today as the person counts it: until their day ends after midnight, it's still yesterday. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    LocalDate today(UUID userId) {
        return days.todayBound(userId);
    }

    /** The day a moment belongs to, by the same rule: a session started at 1 AM is the night before's. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    LocalDate dateOf(UUID userId, Instant at) {
        return days.dayOfBound(userId, at);
    }
}
