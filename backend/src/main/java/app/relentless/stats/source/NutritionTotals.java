package app.relentless.stats.source;

/**
 * A day's food and drink totals (FR-FOOD-01). Any field may be null when no entry carried it.
 *
 * @param alcoholStd standard drinks
 */
public record NutritionTotals(
        Double kcal, Double proteinG, Double carbsG, Double fatG, Double sugarG, Double fibreG, Double alcoholStd) {}
