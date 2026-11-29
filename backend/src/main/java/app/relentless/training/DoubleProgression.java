package app.relentless.training;

import java.math.BigDecimal;
import org.springframework.stereotype.Component;

/**
 * Double progression (SPEC §5.6, the default):
 *
 * <ol>
 *   <li>Take the same set last time, with load L and reps r, and the target range [min, max].
 *   <li>If r ≥ max, suggest L + step. If r is {@code dropRepsThreshold} or more below min, suggest
 *       L − step. Otherwise suggest L. Reps: the same as last time at L, otherwise min.
 *   <li>If the previous set today came in {@code fatigueRepDrop} or more reps below its suggestion,
 *       lower this one by a step.
 *   <li>With no history, the template's starting load at min reps; otherwise today's previous set;
 *       otherwise nothing.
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
        } else if (in.earlierToday() != null) {
            base = new Suggestion(in.earlierToday().load(), in.earlierToday().reps(), "EARLIER_TODAY");
        } else {
            return Suggestion.NONE;
        }
        Suggestion before = in.earlierTodaySuggested();
        if (in.earlierToday() != null
                && before != null
                && before.reps() != null
                && before.reps() - in.earlierToday().reps() >= in.fatigueRepDrop()) {
            base = new Suggestion(easier(base.load(), in), base.reps(), base.basis());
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
