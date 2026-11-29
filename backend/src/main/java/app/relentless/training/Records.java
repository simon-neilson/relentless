package app.relentless.training;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Personal records a session sets (FR-TRN-13, SPEC §5.6): for each exercise the heaviest load, the
 * best estimated one-rep max, the most reps at a load done before, and the highest exercise volume
 * in a session; and the highest session volume for the session. A first ever attempt sets nothing:
 * a record has to beat something.
 */
final class Records {

    private Records() {}

    /** A set that counts, with the id to point at. */
    record Done(UUID setId, BigDecimal counted, int reps) {}

    /** What a session beat. */
    record Found(
            RecordKind kind, UUID exerciseId, BigDecimal value, BigDecimal atLoad, BigDecimal previous, UUID setId) {}

    /**
     * @param today this session's sets of one exercise that count
     * @param prior every earlier set of the exercise that counts
     * @param priorSessionVolumes the exercise's volume in each earlier session
     */
    static List<Found> forExercise(
            UUID exerciseId,
            List<Done> today,
            List<Done> prior,
            List<BigDecimal> priorSessionVolumes,
            int e1rmMaxReps) {
        List<Found> found = new ArrayList<>();
        List<Done> lifted = today.stream().filter(d -> d.reps() > 0).toList();
        List<Done> before = prior.stream().filter(d -> d.reps() > 0).toList();
        if (lifted.isEmpty() || before.isEmpty()) {
            return found;
        }

        Done heaviest = lifted.stream().max(Comparator.comparing(Done::counted)).orElseThrow();
        BigDecimal priorHeaviest = before.stream()
                .map(Done::counted)
                .max(Comparator.naturalOrder())
                .orElseThrow();
        if (heaviest.counted().compareTo(priorHeaviest) > 0) {
            found.add(new Found(
                    RecordKind.HEAVIEST_LOAD, exerciseId, heaviest.counted(), null, priorHeaviest, heaviest.setId()));
        }

        Optional<Done> bestToday = best(lifted, e1rmMaxReps);
        Optional<BigDecimal> bestBefore = best(before, e1rmMaxReps).map(d -> e1rm(d, e1rmMaxReps));
        if (bestToday.isPresent() && bestBefore.isPresent()) {
            BigDecimal value = e1rm(bestToday.get(), e1rmMaxReps);
            if (value.compareTo(bestBefore.get()) > 0) {
                found.add(new Found(
                        RecordKind.BEST_E1RM,
                        exerciseId,
                        value,
                        null,
                        bestBefore.get(),
                        bestToday.get().setId()));
            }
        }

        // Most reps at a load: the biggest gain over the best earlier reps at exactly that load.
        Found mostReps = null;
        for (Done d : lifted) {
            Optional<Integer> priorReps = before.stream()
                    .filter(p -> p.counted().compareTo(d.counted()) == 0)
                    .map(Done::reps)
                    .max(Integer::compare);
            if (priorReps.isPresent() && d.reps() > priorReps.get()) {
                BigDecimal gain = BigDecimal.valueOf(d.reps() - priorReps.get());
                if (mostReps == null
                        || gain.compareTo(mostReps.value().subtract(mostReps.previous())) > 0
                        || (gain.compareTo(mostReps.value().subtract(mostReps.previous())) == 0
                                && d.counted().compareTo(mostReps.atLoad()) > 0)) {
                    mostReps = new Found(
                            RecordKind.MOST_REPS_AT_LOAD,
                            exerciseId,
                            BigDecimal.valueOf(d.reps()),
                            d.counted(),
                            BigDecimal.valueOf(priorReps.get()),
                            d.setId());
                }
            }
        }
        if (mostReps != null) {
            found.add(mostReps);
        }

        BigDecimal volume = lifted.stream()
                .map(d -> d.counted().multiply(BigDecimal.valueOf(d.reps())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        Optional<BigDecimal> priorVolume = priorSessionVolumes.stream().max(Comparator.naturalOrder());
        if (priorVolume.isPresent() && volume.compareTo(priorVolume.get()) > 0) {
            found.add(new Found(RecordKind.EXERCISE_VOLUME, exerciseId, volume, null, priorVolume.get(), null));
        }
        return found;
    }

    /** The session's volume against earlier sessions of the same name. */
    static Optional<Found> forSession(BigDecimal volume, List<BigDecimal> priorVolumes) {
        return priorVolumes.stream()
                .max(Comparator.naturalOrder())
                .filter(best -> volume.compareTo(best) > 0)
                .map(best -> new Found(RecordKind.SESSION_VOLUME, null, volume, null, best, null));
    }

    private static Optional<Done> best(List<Done> sets, int maxReps) {
        return sets.stream()
                .filter(d -> TrainingMaths.e1rm(d.counted(), d.reps(), maxReps) != null)
                .max(Comparator.comparing(d -> e1rm(d, maxReps)));
    }

    private static BigDecimal e1rm(Done d, int maxReps) {
        return TrainingMaths.e1rm(d.counted(), d.reps(), maxReps);
    }
}
