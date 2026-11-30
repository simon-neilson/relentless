package app.relentless.training;

import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/**
 * Double progression (SPEC §5.6, the default):
 *
 * <ol>
 *   <li>The first working set: take the same set last time, with load L and reps r, and the target
 *       range [min, max]. If r ≥ max, suggest L + step. If r is {@code dropRepsThreshold} or more
 *       below min, suggest L − step. Otherwise suggest L. Reps: the same as last time at L,
 *       otherwise min.
 *   <li>Every later set keeps the weight of the previous working set today, so the weight never
 *       jumps between sets. Reps: the same set last time if it was at that weight, otherwise the
 *       reps just done.
 *   <li>Only if {@code fatigueRepDrop} is above 0 (off by default): when the previous set came in
 *       that many reps or more below its suggestion, the next one is a step lighter.
 *   <li>With no history, the template's starting load at min reps; otherwise nothing.
 * </ol>
 *
 * "Up" means harder: for an assisted exercise, that is less assist.
 */
@Component
class DoubleProgression implements Progression {

    @Override
    public String key() {
        return "doubleProgression";
    }

    @Override
    public Suggestion suggest(Input in) {
        Done earlier = in.earlierToday();
        if (earlier != null) {
            Done last = in.last();
            int reps = last != null && last.load().compareTo(earlier.load()) == 0 ? last.reps() : earlier.reps();
            Suggestion carried = new Suggestion(earlier.load(), reps, "EARLIER_TODAY");
            Suggestion before = in.earlierTodaySuggested();
            if (in.fatigueRepDrop() > 0
                    && before != null
                    && before.reps() != null
                    && before.reps() - earlier.reps() >= in.fatigueRepDrop()) {
                return new Suggestion(easier(earlier.load(), in), reps, "EARLIER_TODAY");
            }
            return carried;
        }
        Suggestion base;
        if (in.last() != null) {
            Done last = in.last();
            if (last.reps() >= in.repMax()) {
                base = new Suggestion(harder(last.load(), in), in.repMin(), "LAST_TIME");
            } else if (in.repMin() - last.reps() >= in.dropRepsThreshold()) {
                base = new Suggestion(easier(last.load(), in), in.repMin(), "LAST_TIME");
            } else {
                base = new Suggestion(last.load(), last.reps(), "LAST_TIME");
            }
        } else if (in.startLoad() != null) {
            base = new Suggestion(in.startLoad(), in.repMin(), "START_LOAD");
        } else {
            return Suggestion.NONE;
        }
        return base;
    }

    private static BigDecimal harder(BigDecimal load, Input in) {
        return in.lowerIsHarder() ? down(load, in.step()) : load.add(in.step());
    }

    private static BigDecimal easier(BigDecimal load, Input in) {
        return in.lowerIsHarder() ? load.add(in.step()) : down(load, in.step());
    }

    private static BigDecimal down(BigDecimal load, BigDecimal step) {
        BigDecimal lower = load.subtract(step);
        return lower.signum() < 0 ? BigDecimal.ZERO : lower;
    }
}
