package app.relentless.nutrition;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Energy from macronutrients (FR-FOOD-01), as the person's original nutritionist worked it out:
 * calories follow from the macros rather than being guessed separately, so the two always agree.
 * The app does this sum, not Claude (P2).
 *
 * <p>The general factors, in kcal per gram: protein 4, available carbohydrate 4, fat 9, fibre 2 and
 * alcohol 7. Carbohydrate is available carbohydrate, not counting fibre, as on Australian and New
 * Zealand labels; sugar is part of it, so it adds nothing more. Alcohol comes in standard drinks,
 * converted with the person's grams per standard drink ({@code nutrition.gramsAlcoholPerStandardDrink}).
 */
public final class FoodEnergy {

    static final BigDecimal PROTEIN = new BigDecimal("4");
    static final BigDecimal CARBS = new BigDecimal("4");
    static final BigDecimal FAT = new BigDecimal("9");
    static final BigDecimal FIBRE = new BigDecimal("2");
    static final BigDecimal ALCOHOL = new BigDecimal("7");

    /** The setting with the grams of alcohol in one standard drink. */
    public static final String GRAMS_PER_DRINK = "nutrition.gramsAlcoholPerStandardDrink";

    private FoodEnergy() {}

    /** Whole kcal from grams of each macronutrient and standard drinks of alcohol; nulls count as zero. */
    public static BigDecimal kcal(
            BigDecimal proteinG,
            BigDecimal carbsG,
            BigDecimal fatG,
            BigDecimal fibreG,
            BigDecimal alcoholStd,
            BigDecimal gramsPerDrink) {
        BigDecimal alcoholG = z(alcoholStd).multiply(gramsPerDrink);
        return z(proteinG)
                .multiply(PROTEIN)
                .add(z(carbsG).multiply(CARBS))
                .add(z(fatG).multiply(FAT))
                .add(z(fibreG).multiply(FIBRE))
                .add(alcoholG.multiply(ALCOHOL))
                .setScale(0, RoundingMode.HALF_EVEN);
    }

    private static BigDecimal z(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
