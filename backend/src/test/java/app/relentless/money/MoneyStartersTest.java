package app.relentless.money;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.money.MoneyStarters.CategoryKind;
import org.junit.jupiter.api.Test;

/** The starters are data and load cleanly (FR-MON-02, FR-MON-04). */
class MoneyStartersTest {

    private final MoneyStarters starters = new MoneyStarters();

    @Test
    void startersHaveEveryKindOfCategory() {
        assertThat(starters.categories()).isNotEmpty();
        assertThat(starters.categories().stream().map(MoneyStarters.StarterCategory::kind))
                .contains(CategoryKind.SPENDING, CategoryKind.INCOME, CategoryKind.TRANSFER);
    }

    @Test
    void someAccountKindIsKeptByHandAndSomeCountTowardSavings() {
        assertThat(starters.kinds()).anyMatch(MoneyStarters.AccountKind::byHand);
        assertThat(starters.kinds()).anyMatch(MoneyStarters.AccountKind::savings);
    }
}
