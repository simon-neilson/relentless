package app.relentless.training;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.List;

/**
 * The training calculations of SPEC §5.6: volume, % change, pace and estimated one-rep max. Loads
 * here are counted loads (FR-TRN-22). Pure functions, so they are tested on their own against the
 * spec's worked examples.
 */
public final class TrainingMaths {

    private static final BigDecimal THIRTY = BigDecimal.valueOf(30);

    private TrainingMaths() {}

    /** One logged set, as the calculations see it. */
    public record Figures(BigDecimal counted, int reps, SetKind kind) {

        public BigDecimal volume() {
            return kind.counts() ? counted.multiply(BigDecimal.valueOf(reps)) : BigDecimal.ZERO;
        }
    }

    /** Set volume summed; warm-ups count for nothing. */
    public static BigDecimal volume(Collection<Figures> sets) {
        return sets.stream().map(Figures::volume).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * The change from previous to current, as a fraction (0.055 is +5.5%). Null when there is no
     * previous figure to compare with, never a made-up zero.
     */
    public static Double change(BigDecimal current, BigDecimal previous) {
        if (current == null || previous == null || previous.signum() == 0) {
            return null;
        }
        return current.divide(previous, 10, RoundingMode.HALF_EVEN)
                .subtract(BigDecimal.ONE)
                .doubleValue();
    }

    /** A set done today beside its counterpart last time: same exercise, same set number. */
    public record Pair(Figures today, Figures last) {}

    /**
     * Pace: today's volume for the completed sets that have a counterpart, against the same sets
     * last time (SPEC §5.6). Sets with no counterpart are left out here, though they still count in
     * today's total.
     *
     * @param today today's volume for the sets compared
     * @param last last time's volume for those same sets
     * @param change today against last, as a fraction; null when nothing can be compared
     */
    public record Pace(BigDecimal today, BigDecimal last, Double change) {}

    public static Pace pace(List<Pair> pairs) {
        BigDecimal today = BigDecimal.ZERO;
        BigDecimal last = BigDecimal.ZERO;
        for (Pair pair : pairs) {
            if (pair.today() == null
                    || pair.last() == null
                    || !pair.today().kind().counts()) {
                continue;
            }
            today = today.add(pair.today().volume());
            last = last.add(pair.last().volume());
        }
        return new Pace(today, last, change(today, last));
    }

    /**
     * Estimated one-rep max by the Epley formula, load × (1 + reps ÷ 30). Null above {@code maxReps}
     * ({@code training.e1rmMaxReps}), where the estimate stops being useful, or with no reps.
     */
    public static BigDecimal e1rm(BigDecimal load, int reps, int maxReps) {
        if (load == null || reps < 1 || reps > maxReps) {
            return null;
        }
        return load.multiply(BigDecimal.ONE.add(BigDecimal.valueOf(reps).divide(THIRTY, 10, RoundingMode.HALF_EVEN)))
                .setScale(2, RoundingMode.HALF_EVEN);
    }

    /** Rounded for display and storage: two decimal places. */
    /**
     * A kg figure to keep: 2 places, or 4 when that keeps a figure from pounds exact (15 lb is 6.8039
     * kg, so it shows as 15 lb again, FR-TRN-49).
     */
    public static BigDecimal exactKg(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal two = value.setScale(2, RoundingMode.HALF_EVEN);
        return two.compareTo(value) == 0
                ? two
                : value.setScale(app.relentless.user.WeightUnit.KG_SCALE, RoundingMode.HALF_EVEN);
    }

    public static BigDecimal kg(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_EVEN);
    }

    /** A fraction as a percentage to one decimal place: 0.15325 is 15.3. */
    public static Double percent(Double fraction) {
        return fraction == null
                ? null
                : BigDecimal.valueOf(fraction * 100)
                        .setScale(1, RoundingMode.HALF_EVEN)
                        .doubleValue();
    }
}
