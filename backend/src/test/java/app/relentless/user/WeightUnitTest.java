package app.relentless.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WeightUnitTest {

    @Test
    void poundsGoToKilogramsExactlyAndComeBackAsTyped() {
        // 15 lb is 6.80388555 kg: kept to 4 places, it's 15 lb again, never 14.99.
        BigDecimal kg = WeightUnit.LB.toKg(new BigDecimal("15"));

        assertThat(kg).isEqualByComparingTo("6.8039");
        assertThat(WeightUnit.LB.fromKg(kg, 2)).isEqualByComparingTo("15.00");
        assertThat(WeightUnit.LB.fromKg(WeightUnit.LB.toKg(new BigDecimal("2.5")), 2))
                .isEqualByComparingTo("2.50");
    }

    @Test
    void kilogramsStayAsTheyAre() {
        assertThat(WeightUnit.KG.toKg(new BigDecimal("62.5"))).isEqualByComparingTo("62.5");
        assertThat(WeightUnit.KG.fromKg(new BigDecimal("62.5"), 2)).isEqualByComparingTo("62.50");
        assertThat(WeightUnit.KG.toKg(null)).isNull();
    }

    @Test
    void anAmountMovesBetweenUnits() {
        assertThat(WeightUnit.LB.from(new BigDecimal("100"), WeightUnit.KG, 2)).isEqualByComparingTo("220.46");
        assertThat(WeightUnit.KG.from(new BigDecimal("225"), WeightUnit.LB, 2)).isEqualByComparingTo("102.06");
        assertThat(WeightUnit.LB.from(new BigDecimal("45"), WeightUnit.LB, 2)).isEqualByComparingTo("45");
    }

    @ParameterizedTest
    @CsvSource({
        "2, KG, LB, 5",
        "2.5, KG, LB, 5",
        "5, KG, LB, 10",
        "1.25, KG, LB, 2.5",
        "10, LB, KG, 5",
        "5, LB, KG, 2.5",
        "2.5, LB, KG, 1.25",
        "2.5, KG, KG, 2.5"
    })
    void aStepBecomesTheUsualStepInTheOtherUnit(String step, WeightUnit from, WeightUnit to, String expected) {
        assertThat(to.step(new BigDecimal(step), from)).isEqualByComparingTo(expected);
    }

    @Test
    void theOldUnitsChoiceGivesTheDefault() {
        assertThat(WeightUnit.of(Units.METRIC)).isEqualTo(WeightUnit.KG);
        assertThat(WeightUnit.of(Units.IMPERIAL)).isEqualTo(WeightUnit.LB);
    }
}
