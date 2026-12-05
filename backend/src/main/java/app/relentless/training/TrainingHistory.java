package app.relentless.training;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Looks back through finished sessions (SPEC §5.6): the previous occurrence of the same session,
 * and the last time each exercise was done. "The same session" means the same session name, so
 * week 1 of a new block compares with the last week of the block before, as the spreadsheet does.
 */
@Component
class TrainingHistory {

    /** Finished sessions read at a time while looking back for exercises. */
    private static final int PAGE = 20;
    /** How far back to look for an exercise's last occurrence. */
    private static final int MAX_SESSIONS = 200;

    private final WorkoutSessionRepository sessions;
    private final WorkoutExerciseRepository workoutExercises;
    private final SetEntryRepository sets;

    TrainingHistory(
            WorkoutSessionRepository sessions, WorkoutExerciseRepository workoutExercises, SetEntryRepository sets) {
        this.sessions = sessions;
        this.workoutExercises = workoutExercises;
        this.sets = sets;
    }

    /** One exercise's sets in one finished session, in the order they were done. */
    record Occurrence(WorkoutSession session, List<SetEntry> sets) {

        /** The sets that count, numbered from 1 in order: the "same set" for comparisons. */
        List<SetEntry> working() {
            return sets.stream().filter(s -> s.getKind().counts()).toList();
        }
    }

    /** The most recent finished session with the same name that started before {@code before}. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    Optional<WorkoutSession> previousSame(UUID userId, String name, Instant before, UUID exclude) {
        String wanted = ExerciseService.normal(name);
        return finishedBefore(userId, before, exclude).stream()
                .filter(s -> ExerciseService.normal(s.getName()).equals(wanted))
                .findFirst();
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    List<WorkoutSession> finishedBefore(UUID userId, Instant before, UUID exclude) {
        return sessions
                .findByUserIdAndStatusAndStartedAtBeforeOrderByStartedAtDesc(userId, WorkoutStatus.FINISHED, before)
                .stream()
                .filter(s -> !Objects.equals(s.getId(), exclude))
                .toList();
    }

    /**
     * For each exercise, its sets the last time it was done before {@code before}. The preferred
     * session (the previous same session) wins when it has the exercise.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    Map<UUID, Occurrence> lastOccurrences(
            UUID userId, Set<UUID> exerciseIds, Instant before, UUID exclude, WorkoutSession preferred) {
        Map<UUID, Occurrence> found = new HashMap<>();
        if (exerciseIds.isEmpty()) {
            return found;
        }
        List<WorkoutSession> candidates = new ArrayList<>();
        if (preferred != null) {
            candidates.add(preferred);
        }
        finishedBefore(userId, before, exclude).stream()
                .filter(s -> preferred == null || !Objects.equals(s.getId(), preferred.getId()))
                .limit(MAX_SESSIONS)
                .forEach(candidates::add);
        for (int from = 0; from < candidates.size() && found.size() < exerciseIds.size(); from += PAGE) {
            List<WorkoutSession> page = candidates.subList(from, Math.min(candidates.size(), from + PAGE));
            Map<UUID, Map<UUID, List<SetEntry>>> bySession = setsBySessionAndExercise(page);
            for (WorkoutSession session : page) {
                Map<UUID, List<SetEntry>> byExercise = bySession.getOrDefault(session.getId(), Map.of());
                for (UUID exerciseId : exerciseIds) {
                    if (!found.containsKey(exerciseId) && byExercise.containsKey(exerciseId)) {
                        found.put(exerciseId, new Occurrence(session, byExercise.get(exerciseId)));
                    }
                }
            }
        }
        return found;
    }

    /** Each session's sets by exercise, in the order of the session's exercises, then set number. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    Map<UUID, Map<UUID, List<SetEntry>>> setsBySessionAndExercise(List<WorkoutSession> of) {
        Set<UUID> ids = of.stream().map(WorkoutSession::getId).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Integer> ord = workoutExercises.findBySessionIdInOrderByOrdAsc(ids).stream()
                .collect(Collectors.toMap(WorkoutExercise::getId, WorkoutExercise::getOrd));
        Map<UUID, Map<UUID, List<SetEntry>>> result = new HashMap<>();
        sets.findBySessionIdInOrderBySetNoAsc(ids).stream()
                .sorted(Comparator.comparing((SetEntry s) -> ord.getOrDefault(s.getWorkoutExerciseId(), 0))
                        .thenComparing(SetEntry::getSetNo))
                .forEach(s -> result.computeIfAbsent(s.getSessionId(), k -> new LinkedHashMap<>())
                        .computeIfAbsent(s.getExerciseId(), k -> new ArrayList<>())
                        .add(s));
        return result;
    }

    /** One exercise's sets in each of these sessions, by session. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    Map<UUID, List<SetEntry>> setsOfExercise(List<WorkoutSession> of, UUID exerciseId) {
        Set<UUID> ids = of.stream().map(WorkoutSession::getId).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return sets.findBySessionIdInAndExerciseId(ids, exerciseId).stream()
                .collect(Collectors.groupingBy(SetEntry::getSessionId));
    }

    /** Every finished session before {@code before} that did any of these exercises, with its sets. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    List<SetEntry> priorSets(UUID userId, Set<UUID> exerciseIds, Instant before, UUID exclude) {
        Set<UUID> finished = new HashSet<>(finishedBefore(userId, before, exclude).stream()
                .map(WorkoutSession::getId)
                .toList());
        return sets.findByUserIdAndExerciseIdIn(userId, exerciseIds).stream()
                .filter(s -> finished.contains(s.getSessionId()))
                .toList();
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    Map<UUID, WorkoutSession> sessionsById(UUID userId, Set<UUID> ids) {
        return sessions.findByUserIdAndIdIn(userId, ids).stream()
                .collect(Collectors.toMap(WorkoutSession::getId, Function.identity()));
    }
}
