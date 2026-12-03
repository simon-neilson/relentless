package app.relentless.money;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** A full card or account number is never kept (FR-MON-07). Made-up numbers. */
class MoneyDescriptionsTest {

    @Test
    void longNumbersKeepOnlyTheirLastFourDigits() {
        assertThat(MoneyDescriptions.mask("CARD 4000 1234 5678 9010 CORNER BAKERY"))
                .isEqualTo("CARD ··9010 CORNER BAKERY");
        assertThat(MoneyDescriptions.mask("Transfer to 062-000 12345678")).isEqualTo("Transfer to ··5678");
        assertThat(MoneyDescriptions.mask("ref 123456789012")).isEqualTo("ref ··9012");
    }

    @Test
    void shortNumbersAndPlainWordsStay() {
        assertThat(MoneyDescriptions.mask("Lunch  at   stall 42 on 3/12")).isEqualTo("Lunch at stall 42 on 3/12");
        assertThat(MoneyDescriptions.mask("Store 1234567")).isEqualTo("Store 1234567");
    }

    @Test
    void blankIsNothing() {
        assertThat(MoneyDescriptions.mask("   ")).isNull();
        assertThat(MoneyDescriptions.mask(null)).isNull();
    }
}
