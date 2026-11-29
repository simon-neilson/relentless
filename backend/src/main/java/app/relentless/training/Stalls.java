package app.relentless.training;

import java.math.BigDecimal;
import java.util.List;

/**
 * Stalls (SPEC §5.6): for an exercise, the consecutive most recent weeks in which neither its best
 * estimated one-rep max nor its volume beat what came before. How many weeks counts as a stall is
 * set in the Training context, so the caller decides.
 */
final class Stalls {

    private Stalls() {}

    /** One week of an exercise: its best estimated one-rep max (may be null) and its volume. */
    record Week(BigDecimal bestE1rm, BigDecimal volume) {}

    /** Weeks in a row, ending with the latest, without improvement. 0 when the latest improved. */
    static int weeksWithoutImprovement(List<Week> weeks) {
        BigDecimal bestE1rm = null;
        BigDecimal bestVolume = null;
        int count = 0;
        boolean first = true;
        for (Week week : weeks) {
            boolean better = first || greater(week.bestE1rm(), bestE1rm) || greater(week.volume(), bestVolume);
            count = better ? 0 : count + 1;
            bestE1rm = max(bestE1rm, week.bestE1rm());
            bestVolume = max(bestVolume, week.volume());
            first = false;
        }
        return count;
    }

    private static boolean greater(BigDecimal value, BigDecimal best) {
        return value != null && (best == null || value.compareTo(best) > 0);
    }

    private static BigDecimal max(BigDecimal a, BigDecimal b) {
        if (a == null) {
            return b;
        }
        return b == null || a.compareTo(b) >= 0 ? a : b;
    }
}
