package app.relentless.engagement;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.engine.DayRules;
import app.relentless.settings.SettingsService;
import app.relentless.user.AppUserRepository;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Counts use: per person, their own day, function, client and whether they made the request
 * themselves (FR-ADM-05, D47). A count is all it keeps, never what was asked or when in the day.
 */
@Service
class UsageDays {

    /** The goals function, and the first goal check's step (FR-ADM-05, FR-ADM-17). */
    static final String GOALS = "goals";

    static final String GOAL_CHECK = "goal_check";

    /** How long a person's timezone and day end are reused before they're read again. */
    static final Duration CALENDAR_TTL = Duration.ofMinutes(10);

    private record Calendar(ZoneId zone, int cutoffHour, Instant readAt) {}

    private final EntityManager entityManager;
    private final RowLevelSecurity rowLevelSecurity;
    private final AppUserRepository users;
    private final SettingsService settings;
    private final Clock clock;
    private final Map<UUID, Calendar> calendars = new ConcurrentHashMap<>();
    /** Firsts already recorded, so each costs one insert per server start at most. */
    private final Set<String> firstsKnown = ConcurrentHashMap.newKeySet();

    UsageDays(
            EntityManager entityManager,
            RowLevelSecurity rowLevelSecurity,
            AppUserRepository users,
            SettingsService settings,
            Clock clock) {
        this.entityManager = entityManager;
        this.rowLevelSecurity = rowLevelSecurity;
        this.users = users;
        this.settings = settings;
        this.clock = clock;
    }

    @Transactional
    public void count(UUID userId, String function, Client client, boolean active) {
        rowLevelSecurity.bindUser(userId);
        Instant now = clock.instant();
        Calendar calendar = calendars.get(userId);
        if (calendar == null || calendar.readAt().plus(CALENDAR_TTL).isBefore(now)) {
            calendar = read(userId, now);
            if (calendar == null) {
                return;
            }
            calendars.put(userId, calendar);
        }
        LocalDate day = DayRules.dayOf(now, calendar.zone(), calendar.cutoffHour());
        entityManager
                .createNativeQuery("""
                        insert into usage_day (user_id, day, function, client, active, requests)
                        values (:userId, :day, :function, :client, :active, 1)
                        on conflict (user_id, day, function, client, active)
                        do update set requests = usage_day.requests + 1, updated_at = now()
                        """)
                .setParameter("userId", userId)
                .setParameter("day", day)
                .setParameter("function", function)
                .setParameter("client", client.id())
                .setParameter("active", active)
                .executeUpdate();
        if (active || "device_data".equals(function)) {
            first(userId, function);
            if (active && GOALS.equals(function) && hasGoal(userId)) {
                first(userId, GOAL_CHECK);
            }
        }
    }

    /**
     * The first time this person used a function, and their first goal check (FR-ADM-17). A first
     * is written once and never changed.
     */
    private void first(UUID userId, String step) {
        String key = userId + "|" + step;
        if (firstsKnown.contains(key)) {
            return;
        }
        entityManager
                .createNativeQuery(
                        "insert into first_use (user_id, step) values (:userId, :step) on conflict do nothing")
                .setParameter("userId", userId)
                .setParameter("step", step)
                .executeUpdate();
        firstsKnown.add(key);
    }

    private boolean hasGoal(UUID userId) {
        if (firstsKnown.contains(userId + "|" + GOAL_CHECK)) {
            return false;
        }
        Object found = entityManager
                .createNativeQuery("""
                        select exists (select 1 from derived_target t
                                       where t.user_id = :userId and t.status = 'CONFIRMED')
                        """)
                .setParameter("userId", userId)
                .getSingleResult();
        return Boolean.TRUE.equals(found);
    }

    private Calendar read(UUID userId, Instant now) {
        return users.findById(userId)
                .map(user -> new Calendar(
                        ZoneId.of(user.getTimezone()),
                        settings.value(userId, "day.cutoffHour").asInt(),
                        now))
                .orElse(null);
    }
}
