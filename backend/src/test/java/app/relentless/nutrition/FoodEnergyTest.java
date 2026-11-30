package app.relentless.nutrition;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class FoodEnergyTest {

    private static final BigDecimal TEN = BigDecimal.TEN;

    @Test
    void caloriesFollowFromTheMacros() {
        // 4 × 30 + 4 × 50 + 9 × 10 + 2 × 5 = 420
        assertThat(FoodEnergy.kcal(bd("30"), bd("50"), bd("10"), bd("5"), null, TEN))
                .isEqualByComparingTo("420");
    }

    @Test
    void alcoholCountsAtSevenKcalPerGram() {
        // A schooner of pale ale: 1.6 standard drinks of 10 g is 112 kcal from the alcohol, plus 4 × 13 carbs.
        assertThat(FoodEnergy.kcal(bd("1"), bd("13"), null, null, bd("1.6"), TEN))
                .isEqualByComparingTo("168");
        // With 14 g a standard drink, as in the US.
        assertThat(FoodEnergy.kcal(null, null, null, null, bd("1"), bd("14"))).isEqualByComparingTo("98");
    }

    @Test
    void missingNutrientsCountAsZeroAndTheAnswerIsWhole() {
        assertThat(FoodEnergy.kcal(null, null, null, null, null, TEN)).isEqualByComparingTo("0");
        assertThat(FoodEnergy.kcal(bd("1.3"), null, bd("0.4"), null, null, TEN).scale())
                .isZero();
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
