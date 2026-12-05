package app.relentless.user;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Kilograms or pounds (SPEC FR-TRN-49, D63). Weights are worked out in kg; a figure typed in lb is
 * kept as typed, with its unit, and converted exactly for the maths.
 */
public enum WeightUnit {
    KG,
    LB;

    /** Kilograms in a pound, exactly (the international pound, 1959). */
    public static final BigDecimal KG_PER_LB = new BigDecimal("0.45359237");

    /** The places a weight converted from pounds keeps in kg, so the pounds come back exactly. */
    public static final int KG_SCALE = 4;

    /** The unit an older choice of units implies: imperial weighs in pounds. */
    public static WeightUnit of(Units units) {
        return units == Units.IMPERIAL ? LB : KG;
    }

    /** An amount in this unit, in kg: exact to {@link #KG_SCALE} places from lb, unchanged from kg. */
    public BigDecimal toKg(BigDecimal amount) {
        if (amount == null || this == KG) {
            return amount;
        }
        return amount.multiply(KG_PER_LB).setScale(KG_SCALE, RoundingMode.HALF_EVEN);
    }

    /** A weight in kg, in this unit, to {@code scale} places. */
    public BigDecimal fromKg(BigDecimal kg, int scale) {
        if (kg == null) {
            return null;
        }
        BigDecimal amount = this == KG ? kg : kg.divide(KG_PER_LB, scale + 4, RoundingMode.HALF_EVEN);
        return amount.setScale(scale, RoundingMode.HALF_EVEN);
    }

    /** An amount in another unit, in this one, to {@code scale} places. */
    public BigDecimal from(BigDecimal amount, WeightUnit unit, int scale) {
        if (amount == null) {
            return null;
        }
        return unit == this ? amount : fromKg(unit.toKg(amount), scale);
    }

    /**
     * A weight step set in {@code unit}, as the usual step in this one: plates and stacks come in
     * round numbers, so 2.5 kg is 5 lb rather than 5.51 (FR-TRN-49). Steps between the usual ones
     * go to the nearest.
     */
    public BigDecimal step(BigDecimal step, WeightUnit unit) {
        if (step == null || unit == this) {
            return step;
        }
        BigDecimal converted = from(step, unit, 2);
        BigDecimal[] usual = this == LB ? LB_STEPS : KG_STEPS;
        BigDecimal best = usual[0];
        for (BigDecimal candidate : usual) {
            if (candidate
                            .subtract(converted)
                            .abs()
                            .compareTo(best.subtract(converted).abs())
                    < 0) {
                best = candidate;
            }
        }
        return best;
    }

    private static final BigDecimal[] KG_STEPS = steps("0.5", "1", "1.25", "2", "2.5", "5", "10", "20");
    private static final BigDecimal[] LB_STEPS = steps("1", "2.5", "5", "10", "20", "25", "45");

    private static BigDecimal[] steps(String... values) {
        BigDecimal[] steps = new BigDecimal[values.length];
        for (int i = 0; i < values.length; i++) {
            steps[i] = new BigDecimal(values[i]);
        }
        return steps;
    }

    /** As written beside a number: "kg" or "lb". */
    public String symbol() {
        return this == KG ? "kg" : "lb";
    }
}
