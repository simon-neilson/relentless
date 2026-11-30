package app.relentless.library;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class FoodEstimatesTest {

    @Test
    void aFoodIsKeptUnderItsNameWithoutCountsArticlesOrPlurals() {
        assertThat(FoodEstimates.key("Flat whites")).isEqualTo("flat white");
        assertThat(FoodEstimates.key("a flat white")).isEqualTo("flat white");
        assertThat(FoodEstimates.key("2 Lattes, skim milk")).isEqualTo("latte skim milk");
        assertThat(FoodEstimates.key("Sandwiches")).isEqualTo("sandwich");
        assertThat(FoodEstimates.key("blueberries")).isEqualTo("blueberry");
        assertThat(FoodEstimates.key("hummus")).isEqualTo("hummus");
        assertThat(FoodEstimates.key("glass")).isEqualTo("glass");
    }

    @Test
    void massesShareAPerGramBasisAndVolumesAPerMillilitreOne() {
        assertThat(FoodEstimates.amount(new BigDecimal("0.25"), "kg")).hasValueSatisfying(a -> {
            assertThat(a.basis()).isEqualTo("g");
            assertThat(a.units()).isEqualByComparingTo("250");
        });
        assertThat(FoodEstimates.amount(new BigDecimal("1.5"), "litres")).hasValueSatisfying(a -> {
            assertThat(a.basis()).isEqualTo("ml");
            assertThat(a.units()).isEqualByComparingTo("1500");
        });
    }

    @Test
    void otherUnitsCountThemselvesAndNoUnitIsOneServing() {
        assertThat(FoodEstimates.amount(new BigDecimal("2"), "Cups")).hasValueSatisfying(a -> {
            assertThat(a.basis()).isEqualTo("cup");
            assertThat(a.units()).isEqualByComparingTo("2");
        });
        assertThat(FoodEstimates.amount(null, null)).hasValueSatisfying(a -> {
            assertThat(a.basis()).isEqualTo("serving");
            assertThat(a.units()).isEqualByComparingTo("1");
        });
        assertThat(FoodEstimates.amount(BigDecimal.ZERO, "g")).isEmpty();
    }

    @Test
    void theirWordsMentionAFoodByAnyWordOfItsName() {
        assertThat(FoodEstimates.mentions("two lattes please", "latte")).isTrue();
        assertThat(FoodEstimates.mentions("another flat white", "flat white, full-cream milk"))
                .isTrue();
        assertThat(FoodEstimates.mentions("weight 101.2", "latte")).isFalse();
        assertThat(FoodEstimates.mentions("same again", "latte")).isFalse();
    }
}
