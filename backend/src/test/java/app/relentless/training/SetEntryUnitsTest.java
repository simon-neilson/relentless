package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.user.WeightUnit;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A set keeps the weight as typed, in its unit, and its kg for the maths (FR-TRN-49). */
class SetEntryUnitsTest {

    private static final UUID USER = UUID.randomUUID();

    private static SetEntry typed(String amount, WeightUnit unit, WeightRule rule) {
        SetEntry s = new SetEntry(UUID.randomUUID(), USER, UUID.randomUUID());
        BigDecimal kg = unit.toKg(new BigDecimal(amount));
        s.record(
                SetKind.WORKING,
                new BigDecimal(amount),
                unit,
                rule.counted(kg, null, null),
                null,
                rule,
                10,
                null,
                Instant.parse("2026-12-01T00:00:00Z"),
                null,
                "");
        return s;
    }

    @Test
    void aSetInPoundsShowsAsTypedAndCountsInKilograms() {
        SetEntry s = typed("15", WeightUnit.LB, WeightRule.AS_SHOWN);

        assertThat(s.enteredAmountOrNull()).isEqualByComparingTo("15");
        assertThat(s.getEnteredUnit()).isEqualTo(WeightUnit.LB);
        assertThat(s.getLoadEntered()).isEqualByComparingTo("6.8039");
        assertThat(s.getLoadCounted()).isEqualByComparingTo("6.8039");
        assertThat(s.enteredIn(WeightUnit.LB)).isEqualByComparingTo("15");
        assertThat(s.enteredIn(WeightUnit.KG)).isEqualByComparingTo("6.80");
    }

    @Test
    void aPairOfDumbbellsInPoundsCountsBothExactly() {
        SetEntry s = typed("50", WeightUnit.LB, WeightRule.DUMBBELL_PAIR);

        // 100 lb is 45.359237 kg.
        assertThat(s.getLoadCounted()).isEqualByComparingTo("45.3592");
    }

    @Test
    void aSetInKilogramsKeepsTwoPlaces() {
        SetEntry s = typed("62.5", WeightUnit.KG, WeightRule.AS_SHOWN);

        assertThat(s.getLoadEntered().scale()).isEqualTo(2);
        assertThat(s.enteredAmountOrNull()).isEqualByComparingTo("62.5");
    }

    @Test
    void relabellingKeepsTheNumberAndChangesTheUnit() {
        SetEntry s = typed("66", WeightUnit.KG, WeightRule.AS_SHOWN);

        s.relabel(WeightUnit.LB);

        assertThat(s.enteredAmountOrNull()).isEqualByComparingTo("66");
        assertThat(s.getEnteredUnit()).isEqualTo(WeightUnit.LB);
        assertThat(s.getLoadEntered()).isEqualByComparingTo("29.9371");
        // The caller recounts; until then the counted load is the old one.
        s.recount(WeightRule.AS_SHOWN, s.getLoadEntered());
        assertThat(s.getLoadCounted()).isEqualByComparingTo("29.9371");

        s.relabel(WeightUnit.KG);

        assertThat(s.enteredAmountOrNull()).isEqualByComparingTo("66");
        assertThat(s.getLoadEntered()).isEqualByComparingTo("66");
    }
}
