package app.relentless.library;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** A logged food's name and basis, for saving it to the library and grouping it (FR-FOOD-05). */
class LibraryTest {

    @Test
    void aFoodsNameLeavesOutItsOwnAmount() {
        assertThat(Library.foodName("80 g potato chips", new BigDecimal("80"), "g"))
                .isEqualTo("potato chips");
        assertThat(Library.foodName("Potato chips 80g", new BigDecimal("80"), "g"))
                .isEqualTo("Potato chips");
        assertThat(Library.foodName("Rolled oats, 60 g", new BigDecimal("60.0"), "g"))
                .isEqualTo("Rolled oats");
        assertThat(Library.foodName("2 × Egg", new BigDecimal("2"), "piece")).isEqualTo("Egg");
        assertThat(Library.foodName("2 eggs", new BigDecimal("2"), null)).isEqualTo("eggs");
        assertThat(Library.foodName("2 slices of toast", new BigDecimal("2"), "slice"))
                .isEqualTo("toast");
        assertThat(Library.foodName("Flat white", new BigDecimal("1"), null)).isEqualTo("Flat white");
        assertThat(Library.foodName("Weet-Bix 2", null, null)).isEqualTo("Weet-Bix 2");
        assertThat(Library.foodName("120 g 70% chocolate", new BigDecimal("120"), "g"))
                .isEqualTo("70% chocolate");
    }

    @Test
    void anAmountSavesUnderTheBasisItScalesBy() {
        assertThat(Library.basisFor(new BigDecimal("80"), "g")).isEqualTo(FoodBasis.PER_100G);
        assertThat(Library.basisFor(new BigDecimal("0.2"), "kg")).isEqualTo(FoodBasis.PER_100G);
        assertThat(Library.basisFor(new BigDecimal("1"), "cup")).isEqualTo(FoodBasis.PER_100ML);
        assertThat(Library.basisFor(new BigDecimal("2"), "slice")).isEqualTo(FoodBasis.PER_PIECE);
        assertThat(Library.basisFor(new BigDecimal("2"), null)).isEqualTo(FoodBasis.PER_PIECE);
        assertThat(Library.basisFor(new BigDecimal("1"), "serving")).isEqualTo(FoodBasis.PER_SERVING);
        assertThat(Library.basisFor(null, null)).isEqualTo(FoodBasis.PER_SERVING);

        assertThat(Library.fits(FoodBasis.PER_100G, new BigDecimal("1"), "kg")).isTrue();
        assertThat(Library.fits(FoodBasis.PER_100G, new BigDecimal("1"), "cup")).isFalse();
        assertThat(Library.fits(FoodBasis.PER_PIECE, new BigDecimal("3"), null)).isTrue();
        assertThat(Library.fits(FoodBasis.PER_PIECE, new BigDecimal("30"), "g")).isFalse();
    }
}
