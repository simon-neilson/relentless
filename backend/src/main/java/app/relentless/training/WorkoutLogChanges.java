package app.relentless.training;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sessions changed from outside Train: their activity entry moved, deleted or restored in the Log
 * (FR-TRN-14, FR-HIST-02), past training loaded from a file (FR-TRN-26), and an exercise's records
 * merged. Each runs in the caller's transaction, already bound to the person.
 */
@Component
class WorkoutLogChanges {

    private final WorkoutSessionRepository sessions;
    private final SetEntryRepository sets;
    private final UserCalendar calendar;
    private final WorkoutRefreshes refreshes;
    private final WorkoutCalories calories;
    private final RemovedWorkouts removed;

    WorkoutLogChanges(
            WorkoutSessionRepository sessions,
            SetEntryRepository sets,
            UserCalendar calendar,
            WorkoutRefreshes refreshes,
            WorkoutCalories calories,
            RemovedWorkouts removed) {
        this.sessions = sessions;
        this.sets = sets;
        this.calendar = calendar;
        this.refreshes = refreshes;
        this.calories = calories;
        this.removed = removed;
    }

    // --- Changes made from the Log (FR-TRN-14, FR-HIST-02) ---

    /**
     * The session's activity entry moved in the Log, to another day or time: the session, its sets
     * and records move with it. Previous sessions and records are worked out again from the
     * earlier of the two times, since they depend on what came before.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    void movedInLog(UUID userId, UUID activityEntryId, Duration shift) {
        sessions.findByUserIdAndActivityEntryId(userId, activityEntryId)
                .filter(WorkoutSession::isFinished)
                .ifPresent(session -> {
                    Instant from = session.getStartedAt();
                    Instant start = from.plus(shift);
                    Instant end = session.getEndedAt() == null
                            ? null
                            : session.getEndedAt().plus(shift);
                    session.setTimes(start, end, calendar.dateOf(userId, start));
                    sessions.saveAndFlush(session);
                    List<SetEntry> logged = sets.findBySessionIdOrderBySetNoAsc(session.getId());
                    logged.forEach(set -> set.shift(shift));
                    sets.saveAllAndFlush(logged);
                    refreshes.refreshFrom(userId, from.isBefore(start) ? from : start);
                });
    }

    /** The session's activity entry was deleted in the Log: the session goes too, kept to restore. */
    @Transactional(propagation = Propagation.MANDATORY)
    void removedFromLog(UUID userId, UUID activityEntryId) {
        sessions.findByUserIdAndActivityEntryId(userId, activityEntryId).ifPresent(session -> {
            Instant from = session.getStartedAt();
            sessions.flush();
            removed.keep(userId, session.getId());
            sessions.delete(session);
            sessions.flush();
            refreshes.refreshFrom(userId, from);
        });
    }

    /** The session's activity entry was restored, or its delete undone: the session comes back. */
    @Transactional(propagation = Propagation.MANDATORY)
    void restoredToLog(UUID userId, UUID activityEntryId) {
        sessions.flush();
        removed.restore(userId, activityEntryId)
                .flatMap(id -> sessions.findByIdAndUserId(id, userId))
                .ifPresent(session -> refreshes.refreshFrom(userId, session.getStartedAt()));
    }

    // --- Past training loaded from a file (FR-TRN-26); the caller's transaction is bound to the user. ---

    /**
     * Sessions added from past training: works out the previous session and records of every
     * finished session from the earliest of them on, and records each one's calories.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    void addedFromHistory(UUID userId, List<WorkoutSession> added) {
        if (added.isEmpty()) {
            return;
        }
        sessions.flush();
        sets.flush();
        Instant from = added.stream()
                .map(WorkoutSession::getStartedAt)
                .min(Comparator.naturalOrder())
                .orElseThrow();
        refreshes.refreshFrom(userId, from);
        for (WorkoutSession session : added) {
            calories.record(userId, session);
        }
    }

    /**
     * Gives a finished session a length, from its start, with its sets spread evenly through it in
     * the order they were done. For sessions logged after the fact in a few minutes. The coach's
     * burn estimate is asked for again, since it reads the set times.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    void lengthen(UUID userId, WorkoutSession session, Duration length) {
        Instant start = session.getStartedAt();
        List<SetEntry> logged = new ArrayList<>(sets.findBySessionIdOrderBySetNoAsc(session.getId()));
        logged.sort(Comparator.comparing(SetEntry::getCompletedAt));
        List<Instant> times = spread(start, length, logged.size());
        for (int i = 0; i < logged.size(); i++) {
            SetEntry set = logged.get(i);
            set.shift(Duration.between(set.getCompletedAt(), times.get(i)));
        }
        sets.saveAllAndFlush(logged);
        session.setTimes(start, start.plus(length), session.getOccurredOn());
        session.markKcalStale();
        sessions.saveAndFlush(session);
        refreshes.refresh(userId, session);
        calories.record(userId, session);
    }

    /**
     * When each of a session's sets was done, spread evenly through it: the first a slot in, the last
     * a minute or two before the end.
     */
    static List<Instant> spread(Instant start, Duration length, int sets) {
        List<Instant> times = new ArrayList<>();
        if (sets == 0) {
            return times;
        }
        long usable = Math.max(sets, length.toSeconds() - 120);
        long slot = usable / sets;
        for (int i = 1; i <= sets; i++) {
            times.add(start.plusSeconds(slot * i));
        }
        return times;
    }

    /** Works out again the previous session and records of every finished session from a time on. */
    void recordsFrom(UUID userId, Instant from) {
        refreshes.refreshFrom(userId, from);
    }
}
