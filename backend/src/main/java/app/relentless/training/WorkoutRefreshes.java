package app.relentless.training;

import app.relentless.sessions.SessionCatalog;
import app.relentless.settings.SettingsService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * A finished session's volume, previous session and personal records, worked out again after
 * any change to it or to what came before it (FR-TRN-13, FR-TRN-14, FR-TRN-48). Part of
 * {@link WorkoutService}.
 */
@Component
class WorkoutRefreshes {

    private final WorkoutSessionRepository sessions;
    private final SetEntryRepository sets;
    private final PersonalRecordRepository records;
    private final TrainingHistory history;
    private final SettingsService settings;
    private final SessionEnergy energy;
    private final Clock clock;

    WorkoutRefreshes(
            WorkoutSessionRepository sessions,
            SetEntryRepository sets,
            PersonalRecordRepository records,
            TrainingHistory history,
            SettingsService settings,
            SessionEnergy energy,
            Clock clock) {
        this.sessions = sessions;
        this.sets = sets;
        this.records = records;
        this.history = history;
        this.settings = settings;
        this.energy = energy;
        this.clock = clock;
    }

    void refreshFrom(UUID userId, Instant from) {
        List<WorkoutSession> finished =
                sessions.findByUserIdAndStatusOrderByStartedAtDesc(userId, WorkoutStatus.FINISHED);
        List<WorkoutSession> due = finished.stream()
                .filter(s -> !s.getStartedAt().isBefore(from))
                .sorted(Comparator.comparing(WorkoutSession::getStartedAt))
                .toList();
        if (due.size() <= 1) {
            due.forEach(session -> refresh(userId, session));
            return;
        }
        // Many at once (an import, or an edit far back): read the past once, not once per session,
        // which read the whole history again for each one.
        Map<UUID, List<SetEntry>> logged =
                sets
                        .findBySessionIdInOrderBySetNoAsc(
                                due.stream().map(WorkoutSession::getId).toList())
                        .stream()
                        .collect(Collectors.groupingBy(SetEntry::getSessionId));
        Set<UUID> exerciseIds = logged.values().stream()
                .flatMap(List::stream)
                .filter(SetEntry::isWeightAndReps)
                .map(SetEntry::getExerciseId)
                .collect(Collectors.toSet());
        List<SetEntry> exerciseSets =
                exerciseIds.isEmpty() ? List.of() : sets.findByUserIdAndExerciseIdIn(userId, exerciseIds);
        Past past = new Past() {
            @Override
            public List<SetEntry> logged(WorkoutSession session) {
                return logged.getOrDefault(session.getId(), List.of());
            }

            @Override
            public List<WorkoutSession> finishedBefore(WorkoutSession session) {
                return finished.stream()
                        .filter(s -> s.getStartedAt().isBefore(session.getStartedAt()))
                        .filter(s -> !Objects.equals(s.getId(), session.getId()))
                        .toList();
            }

            @Override
            public List<SetEntry> setsOf(Set<UUID> exercises) {
                return exerciseSets.stream()
                        .filter(s -> exercises.contains(s.getExerciseId()))
                        .toList();
            }
        };
        for (WorkoutSession session : due) {
            refresh(userId, session, past);
        }
    }

    /**
     * What {@link #refresh} reads about a session's past: its own sets, the finished sessions before
     * it (latest first), and every set of some exercises. Read from the database each time, or once
     * for many sessions in {@link #refreshFrom}.
     */
    private interface Past {
        List<SetEntry> logged(WorkoutSession session);

        List<WorkoutSession> finishedBefore(WorkoutSession session);

        List<SetEntry> setsOf(Set<UUID> exerciseIds);
    }

    private Past pastFromDatabase(UUID userId) {
        return new Past() {
            @Override
            public List<SetEntry> logged(WorkoutSession session) {
                return sets.findBySessionIdOrderBySetNoAsc(session.getId());
            }

            @Override
            public List<WorkoutSession> finishedBefore(WorkoutSession session) {
                return history.finishedBefore(userId, session.getStartedAt(), session.getId());
            }

            @Override
            public List<SetEntry> setsOf(Set<UUID> exerciseIds) {
                return exerciseIds.isEmpty() ? List.of() : sets.findByUserIdAndExerciseIdIn(userId, exerciseIds);
            }
        };
    }

    /** Recomputes a finished session's volume, its previous session and the records it set. */
    void refresh(UUID userId, WorkoutSession session) {
        refresh(userId, session, pastFromDatabase(userId));
    }

    private void refresh(UUID userId, WorkoutSession session, Past past) {
        List<SetEntry> logged = past.logged(session);
        BigDecimal volume =
                TrainingMaths.volume(logged.stream().map(SetEntry::figures).toList());
        session.setVolume(TrainingMaths.kg(volume));
        List<WorkoutSession> earlier = past.finishedBefore(session);
        String name = ExerciseService.normal(session.getName());
        Optional<WorkoutSession> previous = earlier.stream()
                .filter(s -> ExerciseService.normal(s.getName()).equals(name))
                .findFirst();
        session.setPrevious(
                previous.map(WorkoutSession::getId).orElse(null),
                previous.map(WorkoutSession::getVolume).orElse(null));
        sessions.saveAndFlush(session);

        records.deleteBySessionId(session.getId());
        records.flush();
        int maxReps = settings.value(userId, "training.e1rmMaxReps").intValue();
        // Records are of weight and reps (FR-TRN-40): a timed or counted set sets none.
        Set<UUID> exerciseIds = logged.stream()
                .filter(SetEntry::isWeightAndReps)
                .map(SetEntry::getExerciseId)
                .collect(Collectors.toCollection(HashSet::new));
        Set<UUID> beforeIds = earlier.stream().map(WorkoutSession::getId).collect(Collectors.toSet());
        List<SetEntry> prior = past.setsOf(exerciseIds).stream()
                .filter(s -> beforeIds.contains(s.getSessionId()))
                .filter(SetEntry::isWeightAndReps)
                .toList();
        List<PersonalRecord> found = new ArrayList<>();
        for (UUID exerciseId : exerciseIds) {
            List<Records.Done> today = done(logged, exerciseId);
            List<SetEntry> before = prior.stream()
                    .filter(s -> s.getExerciseId().equals(exerciseId))
                    .toList();
            List<BigDecimal> priorVolumes = before.stream()
                    .collect(Collectors.groupingBy(
                            SetEntry::getSessionId,
                            Collectors.reducing(
                                    BigDecimal.ZERO, s -> s.figures().volume(), BigDecimal::add)))
                    .values()
                    .stream()
                    .toList();
            for (Records.Found f :
                    Records.forExercise(exerciseId, today, done(before, exerciseId), priorVolumes, maxReps)) {
                found.add(record(userId, session, f));
            }
        }
        List<BigDecimal> priorSessionVolumes = earlier.stream()
                .filter(s -> ExerciseService.normal(s.getName()).equals(name))
                .map(WorkoutSession::getVolume)
                .filter(Objects::nonNull)
                .toList();
        // Where neither direction is better, there's nothing to beat and no record to set.
        boolean comparable = energy.type(userId, session)
                .map(t -> t.better() != SessionCatalog.Better.NEITHER)
                .orElse(true);
        if (comparable) {
            Records.forSession(volume, priorSessionVolumes).ifPresent(f -> found.add(record(userId, session, f)));
        }
        records.saveAllAndFlush(found);
    }

    /** A finished session's sets changed: its volume and records again, and a fresh burn estimate. */
    void refreshEdited(UUID userId, WorkoutSession session) {
        session.markKcalStale();
        sessions.saveAndFlush(session);
        // Later sessions compare against this one, so their previous session and records are
        // worked out again too (FR-TRN-48).
        refreshFrom(userId, session.getStartedAt());
    }

    private static List<Records.Done> done(List<SetEntry> of, UUID exerciseId) {
        return of.stream()
                .filter(s -> s.getExerciseId().equals(exerciseId) && s.getKind().counts())
                .map(s -> new Records.Done(s.getId(), s.getLoadCounted(), s.getReps()))
                .toList();
    }

    private PersonalRecord record(UUID userId, WorkoutSession session, Records.Found f) {
        return new PersonalRecord(
                UUID.randomUUID(),
                userId,
                session.getId(),
                f.exerciseId(),
                f.kind(),
                TrainingMaths.kg(f.value()),
                TrainingMaths.kg(f.atLoad()),
                TrainingMaths.kg(f.previous()),
                f.setId(),
                session.getEndedAt() == null ? clock.instant() : session.getEndedAt());
    }
}
