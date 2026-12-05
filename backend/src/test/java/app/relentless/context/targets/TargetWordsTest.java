package app.relentless.context.targets;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** A goal's name agrees with its target (FR-GOAL-04, D75). */
class TargetWordsTest {

    private static String agreeing(String name, TargetComparator c, String low, String high) {
        return TargetWords.agreeing(name, c, new BigDecimal(low), high == null ? null : new BigDecimal(high));
    }

    @Test
    void aNumberInsideARangeSaysTheRange() {
        assertThat(agreeing("Train 5 days a week", TargetComparator.BETWEEN, "4", "6"))
                .isEqualTo("Train 4 to 6 days a week");
    }

    @Test
    void aNameThatAgreesIsLeftAlone() {
        assertThat(agreeing("Train 4 to 6 days a week", TargetComparator.BETWEEN, "4", "6"))
                .isEqualTo("Train 4 to 6 days a week");
        assertThat(agreeing("Sleep well", TargetComparator.BETWEEN, "7", "9")).isEqualTo("Sleep well");
    }

    @Test
    void anythingElseIsLeftAlone() {
        // Another unit, or not a range: the number may mean something else.
        assertThat(agreeing("Sleep 8 hours", TargetComparator.AT_LEAST, "420", null))
                .isEqualTo("Sleep 8 hours");
        assertThat(agreeing("Steps 12000", TargetComparator.BETWEEN, "8000", "10000"))
                .isEqualTo("Steps 12000");
        assertThat(agreeing("Weight 95 by 1 June", TargetComparator.BETWEEN, "94", "96"))
                .isEqualTo("Weight 95 by 1 June");
    }

    @Test
    void aNameStatingTheOldFigureStatesTheNewOne() {
        assertThat(TargetWords.following("Target weight 95kg", new BigDecimal("95"), new BigDecimal("96")))
                .isEqualTo("Target weight 96kg");
        assertThat(TargetWords.following("Protein 150 g", new BigDecimal("150.0"), new BigDecimal("160")))
                .isEqualTo("Protein 160 g");
        // No old figure, or more than one: left as it is.
        assertThat(TargetWords.following("Daily protein", new BigDecimal("150"), new BigDecimal("160")))
                .isEqualTo("Daily protein");
        assertThat(TargetWords.following("95 by 95", new BigDecimal("95"), new BigDecimal("96")))
                .isEqualTo("95 by 95");
        assertThat(TargetWords.following("Weight 95.5", new BigDecimal("95"), new BigDecimal("96")))
                .isEqualTo("Weight 95.5");
    }
}
