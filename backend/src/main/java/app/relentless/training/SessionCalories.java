package app.relentless.training;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Active kcal for a finished session with no overlapping watch session (SPEC §5.6, FR-TRN-14):
 * duration in minutes × a kcal-per-minute rate learned for that session template from past
 * sessions the watch recorded, or {@code training.defaultKcalPerMin} until enough exist.
 */
final class SessionCalories {

    /** Watch-recorded sessions needed before the learned rate replaces the default. */
    static final int SESSIONS_TO_LEARN = 3;

    private SessionCalories() {}

    /** A past session the watch recorded: its minutes and active kcal. */
    record Recorded(long minutes, int activeKcal) {}

    /** The rate learned from the sessions the watch recorded, or null if too few. */
    static BigDecimal learnedRate(List<Recorded> recorded) {
        List<Recorded> usable = recorded.stream()
                .filter(r -> r.minutes() > 0 && r.activeKcal() > 0)
                .toList();
        if (usable.size() < SESSIONS_TO_LEARN) {
            return null;
        }
        long minutes = usable.stream().mapToLong(Recorded::minutes).sum();
        long kcal = usable.stream().mapToLong(Recorded::activeKcal).sum();
        return BigDecimal.valueOf(kcal).divide(BigDecimal.valueOf(minutes), 4, RoundingMode.HALF_EVEN);
    }

    static int estimate(long minutes, BigDecimal rate) {
        return BigDecimal.valueOf(Math.max(0, minutes))
                .multiply(rate)
                .setScale(0, RoundingMode.HALF_EVEN)
                .intValueExact();
    }
}
