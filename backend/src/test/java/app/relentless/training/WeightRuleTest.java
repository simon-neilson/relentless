package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** The weight rules, with the examples from FR-TRN-22. */
class WeightRuleTest {

    @Test
    void asShownCountsWhatYouEnter() {
        assertThat(WeightRule.AS_SHOWN.counted(kg("213"), null, null)).isEqualByComparingTo("213");
        // A one-arm machine logged as shown counts one side's figures, as the spreadsheet does.
        assertThat(WeightRule.AS_SHOWN.counted(kg("98.2"), null, null)).isEqualByComparingTo("98.2");
    }

    @Test
    void aPairOfDumbbellsCountsBoth() {
        assertThat(WeightRule.DUMBBELL_PAIR.counted(kg("15"), null, null)).isEqualByComparingTo("30");
    }

    @Test
    void eachSideCountsBothSides() {
        assertThat(WeightRule.EACH_SIDE.counted(kg("60"), null, null)).isEqualByComparingTo("120");
    }

    @Test
    void bodyweightMinusAssist() {
        assertThat(WeightRule.BODYWEIGHT_MINUS.counted(kg("30"), kg("100"), null))
                .isEqualByComparingTo("70");
        // An assist heavier than you counts as nothing, never a negative load.
        assertThat(WeightRule.BODYWEIGHT_MINUS.counted(kg("120"), kg("100"), null))
                .isEqualByComparingTo("0");
    }

    @Test
    void bodyweightPlusAdded() {
        assertThat(WeightRule.BODYWEIGHT_PLUS.counted(kg("10"), kg("100"), null))
                .isEqualByComparingTo("110");
    }

    @Test
    void fixedBasePlusAdded() {
        assertThat(WeightRule.BASE_PLUS.counted(kg("20"), null, kg("50"))).isEqualByComparingTo("70");
    }

    @Test
    void rulesThatNeedBodyweightSaySo() {
        assertThat(WeightRule.BODYWEIGHT_MINUS.needsBodyweight()).isTrue();
        assertThat(WeightRule.BODYWEIGHT_PLUS.needsBodyweight()).isTrue();
        assertThat(WeightRule.EACH_SIDE.needsBodyweight()).isFalse();
        assertThatThrownBy(() -> WeightRule.BODYWEIGHT_PLUS.counted(kg("10"), null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WeightRule.BASE_PLUS.counted(kg("10"), null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static BigDecimal kg(String value) {
        return new BigDecimal(value);
    }
}
