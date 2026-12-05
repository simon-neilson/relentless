package app.relentless.training;

import app.relentless.user.WeightUnit;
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
 * actually use and how many sets you did last time. (Rest isn't learned: set 1 takes the session's
 * planned rest and each later set the rest after the set before it, FR-TRN-27.) It reads
 * every finished session that did the exercise, in any block, so a new block starts where the last
 * one left off, and imported history counts as much as sessions logged live.
 */
@Component
class LearnedDefaults {

    /**
     * @param step the smallest jump between two different working-set weights that you have made at
     *     least {@code minSeen} times; null until then
     * @param sets how many sets the last occurrence had; null if the exercise has never been done
     */
    record Learned(BigDecimal step, Integer sets) {

        static final Learned NONE = new Learned(null, null);
    }

    private final TrainingHistory history;
    private final SetEntryRepository sets;

    LearnedDefaults(TrainingHistory history, SetEntryRepository sets) {
        this.history = history;
        this.sets = sets;
    }

    /** Learns each exercise's defaults from the finished sessions before {@code before}. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    Map<UUID, Learned> learn(
            UUID userId,
            Set<UUID> exerciseIds,
            Instant before,
            UUID exclude,
            int minSeen,
            Map<UUID, WeightUnit> units) {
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
        for (Map.Entry<UUID, List<SetEntry>> e : byExercise.entrySet()) {
            Map<UUID, List<SetEntry>> bySession = e.getValue().stream()
                    .sorted(Comparator.comparing(SetEntry::getSetNo))
                    .collect(Collectors.groupingBy(SetEntry::getSessionId, LinkedHashMap::new, Collectors.toList()));
            List<List<SetEntry>> oldestFirst = bySession.entrySet().stream()
                    .sorted(Comparator.comparing((Map.Entry<UUID, List<SetEntry>> s) -> age.get(s.getKey()))
                            .reversed())
                    .map(Map.Entry::getValue)
                    .toList();
            result.put(e.getKey(), from(oldestFirst, minSeen, units.getOrDefault(e.getKey(), WeightUnit.KG)));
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
     * </ul>
     */
    static Learned from(List<List<SetEntry>> oldestFirst, int minSeen) {
        return from(oldestFirst, minSeen, WeightUnit.KG);
    }

    /**
     * The same, with the step in {@code unit}: only sets typed in it count, as typed, so a step in
     * pounds is learned from the pounds (FR-TRN-49).
     */
    static Learned from(List<List<SetEntry>> oldestFirst, int minSeen, WeightUnit unit) {
        if (oldestFirst.isEmpty()) {
            return Learned.NONE;
        }
        List<BigDecimal> loads = new ArrayList<>();
        for (List<SetEntry> occurrence : oldestFirst) {
            for (SetEntry s : occurrence) {
                if (s.getKind() == SetKind.WORKING && s.loadEnteredOrNull() != null && s.getEnteredUnit() == unit) {
                    loads.add(s.enteredAmountOrNull());
                }
            }
        }
        return new Learned(
                step(loads, minSeen), Math.min(12, oldestFirst.getLast().size()));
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

    /** As many sets as last time (FR-TRN-27); the planned number only for an exercise never done. */
    static int plannedSets(int planned, LearnedDefaults.Learned known) {
        return known == null || known.sets() == null ? planned : Math.max(1, Math.min(12, known.sets()));
    }
}
