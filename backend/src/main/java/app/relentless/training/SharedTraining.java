package app.relentless.training;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only training figures for what a person shares with a manager (SPEC FR-SHR-05, FR-SHR-06).
 * Every method takes the session types the share covers and returns nothing outside them, and runs
 * in the caller's transaction, bound to the person after the share was checked (FR-SHR-07). Nothing
 * here returns calories or heart rate.
 */
@Service
public class SharedTraining {

    private final WorkoutSessionRepository sessions;
    private final PersonalRecordRepository records;
    private final UserCalendar calendar;

    SharedTraining(WorkoutSessionRepository sessions, PersonalRecordRepository records, UserCalendar calendar) {
        this.sessions = sessions;
        this.records = records;
        this.calendar = calendar;
    }

    /** One finished session, as a manager may see it in a list. */
    public record SharedSessionLine(
            UUID id,
            LocalDate day,
            String name,
            @Nullable Instant startedAt,
            @Nullable UUID typeId) {}

    /** The person's week so far: its first day and today, in their own calendar. */
    public record Week(LocalDate start, LocalDate today) {}

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Week thisWeek(UUID personId) {
        LocalDate today = calendar.today(personId);
        DayOfWeek start = calendar.weekStart(personId);
        return new Week(today.with(TemporalAdjusters.previousOrSame(start)), today);
    }

    /** The latest finished session of these types. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Optional<SharedSessionLine> lastSession(UUID personId, Set<UUID> typeIds) {
        if (typeIds.isEmpty()) {
            return Optional.empty();
        }
        return sessions.findTop50ByUserIdAndStatusOrderByStartedAtDesc(personId, WorkoutStatus.FINISHED).stream()
                .filter(s -> typeIds.contains(s.getSessionTypeId()))
                .findFirst()
                .map(SharedTraining::line);
    }

    /** Finished sessions of these types on days from {@code from} to {@code to}, newest first. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<SharedSessionLine> sessions(UUID personId, Set<UUID> typeIds, LocalDate from, LocalDate to) {
        if (typeIds.isEmpty()) {
            return List.of();
        }
        return sessions
                .findByUserIdAndStatusAndOccurredOnBetweenOrderByStartedAtAsc(
                        personId, WorkoutStatus.FINISHED, from, to)
                .stream()
                .filter(s -> typeIds.contains(s.getSessionTypeId()))
                .map(SharedTraining::line)
                .toList()
                .reversed();
    }

    /** How many personal records sessions of these types set from the start of a day, in the person's zone. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public int recordsSince(UUID personId, Set<UUID> typeIds, LocalDate day) {
        if (typeIds.isEmpty()) {
            return 0;
        }
        Instant since = day.atStartOfDay(calendar.zone(personId)).toInstant();
        List<WorkoutSession> recent = sessions.findByUserIdAndStatusAndStartedAtGreaterThanEqualOrderByStartedAtAsc(
                personId, WorkoutStatus.FINISHED, since);
        Collection<UUID> ids = recent.stream()
                .filter(s -> typeIds.contains(s.getSessionTypeId()))
                .map(WorkoutSession::getId)
                .toList();
        int count = 0;
        for (UUID id : ids) {
            count += records.findBySessionId(id).size();
        }
        return count;
    }

    private static SharedSessionLine line(WorkoutSession s) {
        return new SharedSessionLine(s.getId(), s.getOccurredOn(), s.getName(), s.getStartedAt(), s.getSessionTypeId());
    }
}
