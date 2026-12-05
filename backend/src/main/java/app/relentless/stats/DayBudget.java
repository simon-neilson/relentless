package app.relentless.stats;

import app.relentless.stats.source.Target;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * A day's calorie budget (FR-TRD-07, SPEC §5.4), the same sums as the clients' budget:
 *
 * <pre>
 *   burn   = Estimated BMR for the whole day + active burn so far
 *   budget = burn − target deficit, or the daily limit when there's no target deficit
 * </pre>
 *
 * <p>With it come the default macro targets for macros without one of the person's own
 * (FR-TRD-17), and the deficit a weight goal is judged on while weigh-ins are few (FR-GOAL-04).
 *
 * @param burn the day's burn
 * @param targetDeficit the deficit aimed for; with a limit, the deficit the limit implies
 * @param budget what may be eaten
 * @param eaten what's been eaten, 0 with nothing logged
 */
public record DayBudget(double burn, double targetDeficit, double budget, double eaten) {

    static final double KCAL_PER_G_PROTEIN = 4;
    static final double KCAL_PER_G_CARBS = 4;
    static final double KCAL_PER_G_FAT = 9;

    private static final Set<String> CEILINGS = Set.of("atMost", "about");
    private static final List<String> BALANCES = List.of("energy.balance", "energy.balanceSmoothed");

    /** The day's budget, or empty with no burn, or no target deficit or limit. */
    public static Optional<DayBudget> of(Double burn, Double eaten, List<Target> targets) {
        if (burn == null) {
            return Optional.empty();
        }
        double ate = eaten == null ? 0 : eaten;
        for (String metric : BALANCES) {
            for (Target t : targets) {
                if (t.metric().equals(metric) && CEILINGS.contains(t.comparator())) {
                    double deficit = -t.value();
                    return Optional.of(new DayBudget(burn, deficit, burn - deficit, ate));
                }
            }
        }
        for (Target t : targets) {
            if (t.metric().equals("intake.kcal") && CEILINGS.contains(t.comparator())) {
                return Optional.of(new DayBudget(burn, burn - t.value(), t.value(), ate));
            }
        }
        return Optional.empty();
    }

    /**
     * The deficit the day is on course for (FR-GOAL-04). On an open day, the target deficit while
     * eating stays within the budget, and the burn less what's eaten once it goes over; on a closed
     * day, the burn less what was eaten.
     */
    public double deficitOnCourse(boolean open) {
        double left = burn - eaten;
        return open ? Math.min(left, targetDeficit) : left;
    }

    /**
     * The default macro targets (FR-TRD-17): one for each of protein, carbs, fat and fibre that has
     * no target of the person's own, from the budget. A target of their own always wins, and the
     * others fit around it.
     */
    public List<Target> defaultMacros(List<Target> own, double proteinShare, double fatShare, double fibrePerThousand) {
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

    /** A macro's own target: its floor, or its only figure. */
    private static Double aim(List<Target> own, String metric) {
        Double found = null;
        for (Target t : own) {
            if (!t.metric().equals(metric)) {
                continue;
            }
            if (t.comparator().equals("atLeast") || found == null) {
                found = t.value();
            }
        }
        return found;
    }
}
