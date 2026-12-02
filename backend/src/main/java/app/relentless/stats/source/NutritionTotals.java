package app.relentless.stats.source;

/**
 * A day's food and drink totals (FR-FOOD-01). Any field may be null when no entry carried it.
 *
 * @param alcoholStd standard drinks
 * @param meals which of breakfast, lunch and dinner have at least one entry (FR-GOAL-12)
 */
public record NutritionTotals(
        Double kcal,
        Double proteinG,
        Double carbsG,
        Double fatG,
        Double sugarG,
        Double fibreG,
        Double alcoholStd,
        Meals meals) {

    public NutritionTotals {
        meals = meals == null ? Meals.NONE : meals;
    }

    /** Totals with no meal known, such as a day imported as one line. */
    public NutritionTotals(
            Double kcal, Double proteinG, Double carbsG, Double fatG, Double sugarG, Double fibreG, Double alcoholStd) {
        this(kcal, proteinG, carbsG, fatG, sugarG, fibreG, alcoholStd, Meals.NONE);
    }

    /**
     * The main meals a day's food was logged in (FR-GOAL-12, FR-FOOD-07). Snacks and drinks aren't
     * meals.
     */
    public record Meals(boolean breakfast, boolean lunch, boolean dinner) {

        public static final Meals NONE = new Meals(false, false, false);

        /** How many of the three have an entry: 0 to 3. */
        public int count() {
            return (breakfast ? 1 : 0) + (lunch ? 1 : 0) + (dinner ? 1 : 0);
        }
    }
}
