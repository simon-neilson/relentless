package app.relentless.stats;

import app.relentless.stats.StatsApi.CalorieBudget;
import app.relentless.stats.StatsApi.CalorieBudgetBasis;
import app.relentless.stats.StatsApi.CalorieBudgetStatus;
import app.relentless.stats.source.Target;
import java.util.ArrayList;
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
 * With the budget come the default macro targets for macros without one of the person's own
 * (FR-TRD-17), and the deficit a weight goal is judged on while weigh-ins are few (FR-GOAL-04).
 */
public final class CalorieBudgets {

    static final double KCAL_PER_G_PROTEIN = 4;
    static final double KCAL_PER_G_CARBS = 4;
    static final double KCAL_PER_G_FAT = 9;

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
    public static @Nullable CalorieBudget of(@Nullable Double out, @Nullable Double eaten, List<Target> targets) {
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
    static Optional<Double> targetDeficit(List<Target> targets) {
        for (String metric : BALANCES) {
            for (Target t : targets) {
                if (t.metric().equals(metric) && CEILINGS.contains(t.comparator())) {
                    return Optional.of(-t.value());
                }
            }
        }
        return Optional.empty();
    }

    /** A daily calorie limit: an intake target of at most, or about. */
    private static Optional<Double> intakeLimit(List<Target> targets) {
        return targets.stream()
                .filter(t -> t.metric().equals(INTAKE) && CEILINGS.contains(t.comparator()))
                .map(Target::value)
                .findFirst();
    }

    /**
     * The deficit the day is on course for (FR-GOAL-04). On an open day, the target deficit while
     * eating stays within the budget, and the burn less what's eaten once it goes over; on a closed
     * day, the burn less what was eaten.
     */
    public static double deficitOnCourse(CalorieBudget budget, boolean open) {
        return open ? Math.min(budget.deficit(), budget.targetDeficit()) : budget.deficit();
    }

    /**
     * The default macro targets (FR-TRD-17): one for each of protein, carbs, fat and fibre that has
     * no target of the person's own, from the budget. A target of their own always wins, and the
     * others fit around it.
     */
    public static List<Target> defaultMacros(
            CalorieBudget day, List<Target> own, double proteinShare, double fatShare, double fibrePerThousand) {
        double budget = day.budget();
        if (budget <= 0) {
            return List.of();
        }
        Double ownProtein = aim(own, "intake.protein");
        Double ownFat = aim(own, "intake.fat");
        double protein = ownProtein != null ? ownProtein : budget * proteinShare / KCAL_PER_G_PROTEIN;
        double fat = ownFat != null ? ownFat : budget * fatShare / KCAL_PER_G_FAT;
        double carbs = Math.max(0, (budget - protein * KCAL_PER_G_PROTEIN - fat * KCAL_PER_G_FAT) / KCAL_PER_G_CARBS);
        double fibre = budget / 1000 * fibrePerThousand;
        List<Target> defaults = new ArrayList<>();
        if (ownProtein == null) {
            defaults.add(new Target("Protein", "intake.protein", "atLeast", protein, "g"));
        }
        if (aim(own, "intake.carbs") == null) {
            defaults.add(new Target("Carbs", "intake.carbs", "about", carbs, "g"));
        }
        if (ownFat == null) {
            defaults.add(new Target("Fat", "intake.fat", "about", fat, "g"));
        }
        if (aim(own, "intake.fibre") == null && fibre > 0) {
            defaults.add(new Target("Fibre", "intake.fibre", "atLeast", fibre, "g"));
        }
        return defaults;
    }

    /**
     * A macro's own target: its floor, or its only figure. Targets come most recently changed first,
     * so with two, the newer one is the aim, as on the app's bar.
     */
    private static @Nullable Double aim(List<Target> own, String metric) {
        Double found = null;
        for (Target t : own) {
            if (!t.metric().equals(metric)) {
                continue;
            }
            if (t.comparator().equals("atLeast")) {
                return t.value();
            }
            if (found == null) {
                found = t.value();
            }
        }
        return found;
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
