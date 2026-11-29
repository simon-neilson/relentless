package app.relentless.training;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Credits a set to muscles (SPEC §5.6, D21): its volume and one set count fully towards each of the
 * exercise's primary muscles, and at {@code secondaryWeight} towards each secondary muscle. Groups
 * add up their muscles.
 */
final class MuscleAttribution {

    private MuscleAttribution() {}

    /** What one muscle gets from a set. */
    record Credit(BigDecimal sets, BigDecimal volume) {

        static final Credit NONE = new Credit(BigDecimal.ZERO, BigDecimal.ZERO);

        Credit plus(Credit other) {
            return new Credit(sets.add(other.sets), volume.add(other.volume));
        }
    }

    /** A set that counts, credited to each muscle the exercise works. */
    static Map<UUID, Credit> credit(Set<ExerciseMuscle> muscles, BigDecimal setVolume, BigDecimal secondaryWeight) {
        Map<UUID, Credit> credit = new HashMap<>();
        for (ExerciseMuscle m : muscles) {
            BigDecimal weight = m.role() == MuscleRole.PRIMARY ? BigDecimal.ONE : secondaryWeight;
            credit.merge(m.muscleId(), new Credit(weight, setVolume.multiply(weight)), Credit::plus);
        }
        return credit;
    }
}
