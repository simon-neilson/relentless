package app.relentless.stats;

import app.relentless.stats.StatsApi.CalorieBudget;
import app.relentless.stats.StatsApi.CalorieBudgetBasis;
import app.relentless.stats.StatsApi.CalorieBudgetStatus;
import app.relentless.stats.StatsApi.TargetView;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Today's calorie budget (FR-TRD-07, SPEC §5.4), worked out here once and sent with the day, so the
 * phone, the web and the coach agree (D74):
 *
 * <pre>
 * burn   = Estimated BMR for the whole day + active burn so far (the day's out)
 * budget = burn − target deficit, or with no target deficit, a daily calorie limit
 * left   = budget − eaten
 * </pre>
 *
 * <p>The cases in {@code testdata/calorie_budget.json} pin the sums for this and both clients' tests.
 */
final class CalorieBudgets {

    private static final Set<String> CEILINGS = Set.of("atMost", "about");
    private static final List<String> BALANCES = List.of("energy.balance", "energy.balanceSmoothed");
    private static final String INTAKE = "intake.kcal";

    private CalorieBudgets() {}

    /**
     * The day's budget; null with no burn worked out, or with neither a target deficit nor a daily
     * calorie limit among the day's targets.
     *
     * @param out the day's burn as sent, rounded
     * @param eaten the day's kcal as sent, rounded; null counts as nothing eaten
     */
    static @Nullable CalorieBudget of(@Nullable Double out, @Nullable Double eaten, List<TargetView> targets) {
        if (out == null) {
            return null;
        }
        double burn = out;
        double ate = eaten == null ? 0 : eaten;
        Optional<Double> deficit = targetDeficit(targets);
        if (deficit.isPresent()) {
            return make(CalorieBudgetBasis.DEFICIT, burn, deficit.get(), burn - deficit.get(), ate);
        }
        return intakeLimit(targets)
                .map(limit -> make(CalorieBudgetBasis.INTAKE_LIMIT, burn, burn - limit, limit, ate))
                .orElse(null);
    }

    /**
     * The target deficit from a daily balance target that caps the balance: "a balance of at most
     * −500" is a 500 kcal deficit. The balance's target first, then the smoothed balance's. A target
     * that only sets a floor isn't one.
     */
    static Optional<Double> targetDeficit(List<TargetView> targets) {
        for (String metric : BALANCES) {
            for (TargetView t : targets) {
                if (t.metric().equals(metric) && CEILINGS.contains(t.comparator())) {
                    return Optional.of(-t.value());
                }
            }
        }
        return Optional.empty();
    }

    /** A daily calorie limit: an intake target of at most, or about. */
    private static Optional<Double> intakeLimit(List<TargetView> targets) {
        return targets.stream()
                .filter(t -> t.metric().equals(INTAKE) && CEILINGS.contains(t.comparator()))
                .map(TargetView::value)
                .findFirst();
    }

    private static CalorieBudget make(
            CalorieBudgetBasis basis, double burn, double targetDeficit, double budget, double eaten) {
        double left = budget - eaten;
        // Fully red once the overshoot has eaten the whole target deficit; with a limit that implies
        // none, once it's a tenth of the burn.
        double scale = targetDeficit > 0 ? targetDeficit : burn * 0.1;
        double severity = left >= 0 ? 0 : scale <= 0 ? 1 : Math.min(1, -left / scale);
        CalorieBudgetStatus status = left >= 0
                ? CalorieBudgetStatus.ON_TRACK
                : severity < 1 ? CalorieBudgetStatus.BEHIND : CalorieBudgetStatus.OVER;
        return new CalorieBudget(
                basis,
                round(burn),
                round(targetDeficit),
                round(budget),
                round(eaten),
                round(left),
                round(burn - eaten),
                round(severity),
                status);
    }

    private static double round(double value) {
        return StatsApi.round(value, 2);
    }
}
