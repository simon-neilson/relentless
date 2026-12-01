package app.relentless.training;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What an exercise's own history says to start with (FR-TRN-27, SPEC §5.6): the weight step you
 * actually use, how many sets you did last time, and the rest you took after each set. It reads
 * every finished session that did the exercise, in any block, so a new block starts where the last
 * one left off, and imported history counts as much as sessions logged live.
 */
@Component
class LearnedDefaults {

    /**
     * @param step the smallest jump between two different working-set weights that you have made at
     *     least {@code minSeen} times; null until then
     * @param sets how many sets the last occurrence had; null if the exercise has never been done
     * @param restBySet for each set number, the rest after that set the most recent time one was
     *     recorded
     */
    record Learned(BigDecimal step, Integer sets, Map<Integer, Rest> restBySet) {

        static final Learned NONE = new Learned(null, null, Map.of());

        /** The rest after set {@code setNo}: learned for that set, else for the nearest set before it. */
        Integer restAfter(int setNo) {
            Rest found = recorded(setNo);
            return found == null ? null : found.seconds();
        }

        /**
         * The rest after set {@code setNo} while the session plans {@code planned}: the learned one,
         * unless it was recorded under a different planned rest. Then the block or exercise has been
         * changed since, and the change wins.
         */
        Integer restAfter(int setNo, int planned) {
            Rest found = recorded(setNo);
            if (found == null || (found.planned() != null && found.planned() != planned)) {
                return null;
            }
            return found.seconds();
        }

        private Rest recorded(int setNo) {
            Rest found = null;
            for (Map.Entry<Integer, Rest> e : restBySet.entrySet()) {
                if (e.getKey() <= setNo) {
                    found = e.getValue();
                }
            }
            return found;
        }
    }

    /**
     * A rest recorded after a set.
     *
     * @param seconds the rest taken
     * @param planned the session's planned rest for the exercise when it was recorded; null if unknown
     */
    record Rest(int seconds, Integer planned) {}

    private final TrainingHistory history;
    private final SetEntryRepository sets;
    private final WorkoutExerciseRepository workoutExercises;

    LearnedDefaults(TrainingHistory history, SetEntryRepository sets, WorkoutExerciseRepository workoutExercises) {
        this.history = history;
        this.sets = sets;
        this.workoutExercises = workoutExercises;
    }

    /** Learns each exercise's defaults from the finished sessions before {@code before}. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    Map<UUID, Learned> learn(UUID userId, Set<UUID> exerciseIds, Instant before, UUID exclude, int minSeen) {
        Map<UUID, Learned> result = new HashMap<>();
        if (exerciseIds.isEmpty()) {
            return result;
        }
        List<WorkoutSession> finished = history.finishedBefore(userId, before, exclude);
        Map<UUID, Integer> age = new HashMap<>();
        for (int i = 0; i < finished.size(); i++) {
            age.put(finished.get(i).getId(), i);
        }
        Map<UUID, List<SetEntry>> byExercise = sets.findByUserIdAndExerciseIdIn(userId, exerciseIds).stream()
                .filter(s -> age.containsKey(s.getSessionId()))
                .collect(Collectors.groupingBy(SetEntry::getExerciseId));
        // The rest each session planned, to tell whether a learned rest still applies.
        Map<UUID, Integer> planned = workoutExercises
                .findAllById(byExercise.values().stream()
                        .flatMap(List::stream)
                        .filter(s -> s.getRestSecondsActual() != null && s.getWorkoutExerciseId() != null)
                        .map(SetEntry::getWorkoutExerciseId)
                        .collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(WorkoutExercise::getId, WorkoutExercise::getRestSeconds));
        for (Map.Entry<UUID, List<SetEntry>> e : byExercise.entrySet()) {
            Map<UUID, List<SetEntry>> bySession = e.getValue().stream()
                    .sorted(Comparator.comparing(SetEntry::getSetNo))
                    .collect(Collectors.groupingBy(SetEntry::getSessionId, LinkedHashMap::new, Collectors.toList()));
            List<List<SetEntry>> oldestFirst = bySession.entrySet().stream()
                    .sorted(Comparator.comparing((Map.Entry<UUID, List<SetEntry>> s) -> age.get(s.getKey()))
                            .reversed())
                    .map(Map.Entry::getValue)
                    .toList();
            result.put(e.getKey(), from(oldestFirst, minSeen, planned));
        }
        return result;
    }

    /**
     * Learns from one exercise's occurrences, oldest first, each with its sets in order.
     *
     * <ul>
     *   <li>Step: walk every working set in order, across sessions, and note each change of weight.
     *       The smallest change seen at least {@code minSeen} times is the step. Weights used only
     *       once and odd jumps don't count, and big jumps (a deload, a new block) never beat a small
     *       one you keep making.
     *   <li>Sets: the number of sets in the latest occurrence, warm-ups and drop sets included, up to
     *       12.
     *   <li>Rest: for each set number, the newest occurrence that recorded a rest after that set,
     *       with the rest that session planned. Imported sessions record none, so they leave the rest
     *       to the exercise.
     * </ul>
     */
    static Learned from(List<List<SetEntry>> oldestFirst, int minSeen) {
        return from(oldestFirst, minSeen, Map.of());
    }

    /** As {@link #from(List, int)}, with each session's planned rest by workout exercise id. */
    static Learned from(List<List<SetEntry>> oldestFirst, int minSeen, Map<UUID, Integer> planned) {
        if (oldestFirst.isEmpty()) {
            return Learned.NONE;
        }
        List<BigDecimal> loads = new ArrayList<>();
        for (List<SetEntry> occurrence : oldestFirst) {
            for (SetEntry s : occurrence) {
                if (s.getKind() == SetKind.WORKING && s.getLoadEntered() != null) {
                    loads.add(s.getLoadEntered());
                }
            }
        }
        return new Learned(
                step(loads, minSeen), Math.min(12, oldestFirst.getLast().size()), rests(oldestFirst, planned));
    }

    /**
     * The smallest change between consecutive different loads seen at least {@code minSeen} times.
     * A weight used fewer than {@code minSeen} times is left out first, so a one-off typo (60, 61,
     * 60) doesn't make two jumps of 1 kg.
     */
    static BigDecimal step(List<BigDecimal> loads, int minSeen) {
        int times = Math.max(1, minSeen);
        List<BigDecimal> normal = loads.stream()
                .map(l -> TrainingMaths.kg(l).stripTrailingZeros())
                .toList();
        Map<BigDecimal, Long> used = normal.stream().collect(Collectors.groupingBy(l -> l, Collectors.counting()));
        List<BigDecimal> kept =
                normal.stream().filter(l -> used.get(l) >= times).toList();
        Map<BigDecimal, Integer> seen = new TreeMap<>();
        for (int i = 1; i < kept.size(); i++) {
            BigDecimal jump = kept.get(i).subtract(kept.get(i - 1)).abs();
            if (jump.signum() > 0) {
                seen.merge(jump.stripTrailingZeros(), 1, Integer::sum);
            }
        }
        return seen.entrySet().stream()
                .filter(e -> e.getValue() >= times)
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(null);
    }

    private static Map<Integer, Rest> rests(List<List<SetEntry>> oldestFirst, Map<UUID, Integer> planned) {
        Map<Integer, Rest> rests = new TreeMap<>();
        for (List<SetEntry> occurrence : oldestFirst.reversed()) {
            for (SetEntry s : occurrence) {
                if (s.getRestSecondsActual() != null) {
                    rests.putIfAbsent(
                            s.getSetNo(),
                            new Rest(
                                    s.getRestSecondsActual(),
                                    s.getWorkoutExerciseId() == null ? null : planned.get(s.getWorkoutExerciseId())));
                }
            }
        }
        return rests;
    }
}
