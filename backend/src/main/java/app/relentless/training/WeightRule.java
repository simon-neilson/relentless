package app.relentless.training;

import java.math.BigDecimal;

/**
 * How the weight you enter for an exercise is counted (FR-TRN-22, SPEC §5.6). Volume, records,
 * estimated one-rep max and pace all use the counted load; the steppers and suggested weights work
 * on the entered load.
 */
public enum WeightRule {
    /** The weight on the stack, bar or plates. Leg press 213 kg counts 213 kg. */
    AS_SHOWN,
    /** One dumbbell is entered; both are counted. 15 kg each counts 30 kg. */
    DUMBBELL_PAIR,
    /** One leg or arm is entered; both sides are counted. 60 kg each leg counts 120 kg. */
    EACH_SIDE,
    /** The assistance or offset is entered; bodyweight minus it is counted. */
    BODYWEIGHT_MINUS,
    /** The added weight (belt, vest) is entered; bodyweight plus it is counted. */
    BODYWEIGHT_PLUS,
    /** The added weight is entered; a fixed base plus it is counted. */
    BASE_PLUS;

    /** Whether the counted load needs the user's bodyweight. */
    public boolean needsBodyweight() {
        return this == BODYWEIGHT_MINUS || this == BODYWEIGHT_PLUS;
    }

    /**
     * The load to count for an entered weight.
     *
     * @param entered what the user entered, in kg
     * @param bodyweight the bodyweight to use; required only when {@link #needsBodyweight()}
     * @param base the exercise's fixed base; required only for {@link #BASE_PLUS}
     * @return never negative: an assist heavier than you counts as zero
     */
    public BigDecimal counted(BigDecimal entered, BigDecimal bodyweight, BigDecimal base) {
        BigDecimal load = switch (this) {
            case AS_SHOWN -> entered;
            case DUMBBELL_PAIR, EACH_SIDE -> entered.multiply(BigDecimal.TWO);
            case BODYWEIGHT_MINUS -> require(bodyweight, "bodyweight").subtract(entered);
            case BODYWEIGHT_PLUS -> require(bodyweight, "bodyweight").add(entered);
            case BASE_PLUS -> require(base, "base load").add(entered);
        };
        return load.signum() < 0 ? BigDecimal.ZERO.setScale(load.scale()) : load;
    }

    private BigDecimal require(BigDecimal value, String what) {
        if (value == null) {
            throw new IllegalArgumentException(name() + " needs a " + what);
        }
        return value;
    }
}
