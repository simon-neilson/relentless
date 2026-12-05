package app.relentless.reminders;

import app.relentless.common.crypto.SealedValues;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.context.UserToday;
import app.relentless.context.targets.TargetService;
import app.relentless.reminders.RemindersApi.CustomReminder;
import app.relentless.reminders.RemindersApi.CustomReminderRequest;
import app.relentless.reminders.RemindersApi.QuietHoursResponse;
import app.relentless.reminders.RemindersApi.QuietPeriod;
import app.relentless.reminders.RemindersApi.QuietPeriodInput;
import app.relentless.reminders.RemindersApi.ReminderTie;
import app.relentless.reminders.RemindersApi.RemindersResponse;
import app.relentless.settings.SettingsService;
import java.sql.Date;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reminders of your own (FR-NOT-03) and quiet hours (FR-NOT-04). They're saved to the account, so
 * they follow you to a new phone; the phone schedules them itself (FR-NOT-01).
 */
@Service
public class RemindersService {

    /** The setting that caps reminders of your own, kept low for an iPhone's 64 (FR-IOS-05). */
    static final String MAX_CUSTOM = "reminders.maxCustom";

    /** The most quiet periods. */
    static final int MAX_QUIET = 8;

    private final JdbcTemplate jdbc;
    /** A reminder's name, encrypted (SPEC FR-KEY-01); when it's due stays readable, to schedule it. */
    private static final String REMINDER_NAME = "custom_reminder.name";

    /** A session template's name, encrypted (SPEC FR-KEY-01). */
    private static final String TEMPLATE_NAME = "session_template.name";

    private final SealedValues sealed;
    private final RowLevelSecurity rowLevelSecurity;
    private final TargetService targets;
    private final SettingsService settings;
    private final UserToday userToday;

    RemindersService(
            JdbcTemplate jdbc,
            SealedValues sealed,
            RowLevelSecurity rowLevelSecurity,
            TargetService targets,
            SettingsService settings,
            UserToday userToday) {
        this.jdbc = jdbc;
        this.sealed = sealed;
        this.rowLevelSecurity = rowLevelSecurity;
        this.targets = targets;
        this.settings = settings;
        this.userToday = userToday;
    }

    /** Your reminders and quiet hours, with whether each tied reminder is done on {@code date}. */
    @Transactional
    public RemindersResponse get(UUID userId, LocalDate date) {
        rowLevelSecurity.bindUser(userId);
        return getBound(userId, date);
    }

    RemindersResponse getBound(UUID userId, LocalDate date) {
        return new RemindersResponse(remindersBound(userId, date), quietBound(userId), maxCustom(userId));
    }

    @Transactional
    public CustomReminder create(UUID userId, CustomReminderRequest request, LocalDate date) {
        rowLevelSecurity.bindUser(userId);
        return createBound(userId, request, date);
    }

    /** Makes a reminder, for callers already bound to the user, such as the assistant. */
    CustomReminder createBound(UUID userId, CustomReminderRequest request, LocalDate date) {
        UUID id = request.id() == null ? UUID.randomUUID() : request.id();
        List<UUID> existing = jdbc.queryForList("select id from custom_reminder where user_id = ?", UUID.class, userId);
        if (existing.contains(id)) {
            // A retried create: it's already there.
            return find(userId, id, date);
        }
        int max = maxCustom(userId);
        if (existing.size() >= max) {
            throw Problems.conflict(
                    "You have " + max + " reminders of your own, the most there can be. Remove one first.");
        }
        checkTie(userId, request);
        Integer position = jdbc.queryForObject(
                "select coalesce(max(position) + 1, 0) from custom_reminder where user_id = ?", Integer.class, userId);
        jdbc.update(
                """
                insert into custom_reminder (id, user_id, name, days, minute_of_day, tie_kind, tie_id, position)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                id,
                userId,
                sealed.seal(userId, REMINDER_NAME, request.name().strip()),
                mask(request.days()),
                request.minuteOfDay(),
                request.tie() == null ? null : request.tie().name(),
                request.tieId(),
                position);
        return find(userId, id, date);
    }

    @Transactional
    public CustomReminder update(UUID userId, UUID id, CustomReminderRequest request, LocalDate date) {
        rowLevelSecurity.bindUser(userId);
        checkTie(userId, request);
        int changed = jdbc.update(
                """
                update custom_reminder
                set name = ?, days = ?, minute_of_day = ?, tie_kind = ?, tie_id = ?, updated_at = now()
                where user_id = ? and id = ?
                """,
                sealed.seal(userId, REMINDER_NAME, request.name().strip()),
                mask(request.days()),
                request.minuteOfDay(),
                request.tie() == null ? null : request.tie().name(),
                request.tieId(),
                userId,
                id);
        if (changed == 0) {
            throw Problems.notFound("No such reminder");
        }
        return find(userId, id, date);
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        jdbc.update("delete from custom_reminder where user_id = ? and id = ?", userId, id);
    }

    /** Replaces every quiet period. */
    @Transactional
    public QuietHoursResponse putQuietHours(UUID userId, List<QuietPeriodInput> periods) {
        rowLevelSecurity.bindUser(userId);
        if (periods.size() > MAX_QUIET) {
            throw Problems.badRequest("There can be at most " + MAX_QUIET + " quiet periods.");
        }
        for (QuietPeriodInput period : periods) {
            if (period.startMinute() == period.endMinute()) {
                throw Problems.badRequest("A quiet period has to end at a different time from when it starts.");
            }
        }
        jdbc.update("delete from quiet_period where user_id = ?", userId);
        int position = 0;
        for (QuietPeriodInput period : periods) {
            jdbc.update(
                    """
                    insert into quiet_period (id, user_id, days, start_minute, end_minute, position)
                    values (?, ?, ?, ?, ?, ?)
                    """,
                    UUID.randomUUID(),
                    userId,
                    mask(period.days()),
                    period.startMinute(),
                    period.endMinute(),
                    position++);
        }
        return new QuietHoursResponse(quietBound(userId));
    }

    int maxCustom(UUID userId) {
        return settings.value(userId, MAX_CUSTOM).intValue();
    }

    private CustomReminder find(UUID userId, UUID id, LocalDate date) {
        return remindersBound(userId, date).stream()
                .filter(r -> r.id().equals(id))
                .findFirst()
                .orElseThrow(() -> Problems.notFound("No such reminder"));
    }

    private record Row(UUID id, String name, int days, int minuteOfDay, ReminderTie tie, UUID tieId) {}

    List<CustomReminder> remindersBound(UUID userId, LocalDate date) {
        List<Row> rows = jdbc.query(
                """
                select id, name, days, minute_of_day, tie_kind, tie_id from custom_reminder
                where user_id = ? order by position, created_at, id
                """,
                (rs, i) -> new Row(
                        rs.getObject(1, UUID.class),
                        sealed.text(userId, REMINDER_NAME, rs.getBytes(2)),
                        rs.getInt(3),
                        rs.getInt(4),
                        rs.getString(5) == null ? null : ReminderTie.valueOf(rs.getString(5)),
                        rs.getObject(6, UUID.class)),
                userId);
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> names = tieNames(userId, rows, date);
        List<CustomReminder> reminders = new ArrayList<>();
        for (Row row : rows) {
            UUID tieId = row.tieId();
            String tieName = null;
            if (row.tie() == ReminderTie.SESSION) {
                Session session = session(userId, tieId);
                if (session != null) {
                    tieId = session.id();
                    tieName = session.name();
                }
            } else if (row.tie() != null) {
                tieName = names.get(tieId);
            }
            Row resolved = new Row(row.id(), row.name(), row.days(), row.minuteOfDay(), row.tie(), tieId);
            reminders.add(new CustomReminder(
                    row.id(),
                    row.name(),
                    days(row.days()),
                    row.minuteOfDay(),
                    row.tie(),
                    tieId,
                    tieName,
                    date != null && tieName != null && done(userId, resolved, date)));
        }
        return reminders;
    }

    List<QuietPeriod> quietBound(UUID userId) {
        return jdbc.query(
                """
                select id, days, start_minute, end_minute from quiet_period
                where user_id = ? order by position, created_at, id
                """,
                (rs, i) -> new QuietPeriod(rs.getObject(1, UUID.class), days(rs.getInt(2)), rs.getInt(3), rs.getInt(4)),
                userId);
    }

    /** The names of what the reminders are tied to, by id. Anything that's gone is left out. */
    private Map<UUID, String> tieNames(UUID userId, List<Row> rows, LocalDate date) {
        Map<UUID, String> names = new HashMap<>();
        if (rows.stream().anyMatch(r -> r.tie() == ReminderTie.HABIT || r.tie() == ReminderTie.GOAL)) {
            for (TargetService.Goal goal :
                    targets.goalsBound(userId, date == null ? userToday.dateBound(userId) : date)) {
                names.put(goal.target().id(), goal.target().name());
            }
        }
        return names;
    }

    /**
     * The session a reminder's tie stands for now. A new block is usually a copy of the last, with
     * new sessions of the same names, so a reminder tied to Push follows Push into the active block.
     * Null when the session has gone.
     */
    private Session session(UUID userId, UUID templateId) {
        List<Session> tied = jdbc.query(
                """
                select st.id, st.name, b.status = 'ACTIVE' from session_template st join block b on b.id = st.block_id
                where st.user_id = ? and st.id = ?
                """,
                (rs, i) -> new Session(
                        rs.getObject(1, UUID.class),
                        sealed.text(userId, TEMPLATE_NAME, rs.getBytes(2)),
                        rs.getBoolean(3)),
                userId,
                templateId);
        if (tied.isEmpty()) {
            return null;
        }
        Session session = tied.getFirst();
        if (session.active()) {
            return session;
        }
        return activeSessions(userId).stream()
                .filter(s -> s.name().equalsIgnoreCase(session.name()))
                .findFirst()
                .orElse(session);
    }

    record Session(UUID id, String name, boolean active) {}

    /** The active block's sessions, in order. */
    List<Session> activeSessions(UUID userId) {
        return jdbc.query(
                """
                select st.id, st.name from session_template st join block b on b.id = st.block_id
                where st.user_id = ? and b.status = 'ACTIVE' order by st.ord
                """,
                (rs, i) -> new Session(
                        rs.getObject(1, UUID.class), sealed.text(userId, TEMPLATE_NAME, rs.getBytes(2)), true),
                userId);
    }

    private boolean done(UUID userId, Row row, LocalDate date) {
        return switch (row.tie()) {
            case HABIT ->
                Boolean.TRUE.equals(jdbc.queryForObject(
                        "select exists (select 1 from habit_tick where user_id = ? and target_id = ? and occurred_on = ?)",
                        Boolean.class,
                        userId,
                        row.tieId(),
                        Date.valueOf(date)));
            case SESSION ->
                Boolean.TRUE.equals(jdbc.queryForObject("""
                        select exists (select 1 from workout_session
                        where user_id = ? and session_template_id = ? and occurred_on = ? and status = 'FINISHED')
                        """, Boolean.class, userId, row.tieId(), Date.valueOf(date)));
            case GOAL -> false;
        };
    }

    /** A tie names something of the user's that's there: a habit goal, any goal, or a session. */
    private void checkTie(UUID userId, CustomReminderRequest request) {
        if ((request.tie() == null) != (request.tieId() == null)) {
            throw Problems.badRequest("Give both what the reminder is tied to and its id, or neither.");
        }
        if (request.tie() == null) {
            return;
        }
        switch (request.tie()) {
            case HABIT, GOAL -> {
                List<String> metrics = jdbc
                        .queryForList(
                                "select metric from derived_target where user_id = ? and id = ?",
                                byte[].class,
                                userId,
                                request.tieId())
                        .stream()
                        .map(stored -> sealed.text(userId, "derived_target.metric", stored))
                        .toList();
                if (metrics.isEmpty()) {
                    throw Problems.badRequest("That goal isn't one of yours.");
                }
                if (request.tie() == ReminderTie.HABIT && !TargetService.isHabit(metrics.getFirst())) {
                    throw Problems.badRequest("That goal isn't a habit, so there's nothing to tick.");
                }
            }
            case SESSION -> {
                Boolean found = jdbc.queryForObject(
                        "select exists (select 1 from session_template where user_id = ? and id = ?)",
                        Boolean.class,
                        userId,
                        request.tieId());
                if (!Boolean.TRUE.equals(found)) {
                    throw Problems.badRequest("That session isn't one of yours.");
                }
            }
        }
    }

    /** Days as the bit mask the tables keep: Monday 1, Tuesday 2, and so on to Sunday 64. */
    static int mask(List<DayOfWeek> days) {
        int mask = 0;
        for (DayOfWeek day : days) {
            mask |= 1 << (day.getValue() - 1);
        }
        return mask;
    }

    static List<DayOfWeek> days(int mask) {
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        for (DayOfWeek day : DayOfWeek.values()) {
            if ((mask & (1 << (day.getValue() - 1))) != 0) {
                days.add(day);
            }
        }
        return List.copyOf(days);
    }
}
