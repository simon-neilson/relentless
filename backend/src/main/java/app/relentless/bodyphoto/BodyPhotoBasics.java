package app.relentless.bodyphoto;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.logging.EntryService;
import app.relentless.settings.SettingsService;
import app.relentless.user.AppUserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** What every body photo operation checks and needs about the user: consents, time zone, today and the undo window. */
@Component
class BodyPhotoBasics {

    private final ConsentService consents;
    private final AppUserRepository users;
    private final SettingsService settings;
    private final EntryService entries;
    private final RowLevelSecurity rowLevelSecurity;
    private final Clock clock;
    private final TransactionTemplate transactions;

    BodyPhotoBasics(
            ConsentService consents,
            AppUserRepository users,
            SettingsService settings,
            EntryService entries,
            RowLevelSecurity rowLevelSecurity,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.consents = consents;
        this.users = users;
        this.settings = settings;
        this.entries = entries;
        this.rowLevelSecurity = rowLevelSecurity;
        this.clock = clock;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    void requireConsents(UUID userId) {
        requireHealthDataConsent(userId);
        if (!consents.isCurrent(userId, ConsentKind.BODY_PHOTOS)) {
            throw Problems.of(HttpStatus.FORBIDDEN, "Agree to body photos first.");
        }
    }

    void requireHealthDataConsent(UUID userId) {
        if (!consents.isCurrent(userId, ConsentKind.HEALTH_DATA)) {
            throw Problems.of(HttpStatus.FORBIDDEN, "Agree to storing your health information first.");
        }
    }

    static void checkDate(LocalDate day, LocalDate today) {
        if (day.isAfter(today.plusDays(1))) {
            throw Problems.badRequest("A body photo can't be dated in the future.");
        }
        if (day.isBefore(LocalDate.of(1900, 1, 1))) {
            throw Problems.badRequest("That date is too far back.");
        }
    }

    ZoneId zone(UUID userId) {
        return ZoneId.of(users.findById(userId).orElseThrow().getTimezone());
    }

    int undoSeconds(UUID userId) {
        return settings.value(userId, "undo.seconds").asInt();
    }

    Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    static Instant at(LocalDate day, LocalTime time, ZoneId zone) {
        return time == null ? null : day.atTime(time).atZone(zone).toInstant();
    }

    static LocalTime localTime(Instant at, ZoneId zone) {
        return at == null ? null : at.atZone(zone).toLocalTime().truncatedTo(ChronoUnit.MINUTES);
    }

    static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    /** The day a photo taken now belongs to. */
    LocalDate today(UUID userId) {
        return entries.currentDay(userId);
    }

    /** Runs work in its own transaction bound to the user. */
    <T> T bound(UUID userId, java.util.function.Supplier<T> work) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        });
    }
}
