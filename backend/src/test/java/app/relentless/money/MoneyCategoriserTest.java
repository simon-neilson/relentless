package app.relentless.money;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.money.MoneyCategoriser.By;
import app.relentless.money.MoneyCategoriser.Placed;
import app.relentless.money.MoneyCategoriser.Rule;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Rules first and confirmed, then starter words as suggestions (FR-MON-05). Made-up payees. */
class MoneyCategoriserTest {

    private static final UUID ACCOUNT = UUID.randomUUID();
    private static final UUID OTHER_ACCOUNT = UUID.randomUUID();
    private static final UUID GROCERIES = UUID.randomUUID();
    private static final UUID EATING_OUT = UUID.randomUUID();
    private static final UUID TREATS = UUID.randomUUID();

    private static final Map<String, List<String>> WORDS =
            Map.of("groceries", List.of("supermarket", "grocer"), "eating_out", List.of("cafe", "bakery"));
    private static final Map<String, UUID> STARTERS = Map.of("groceries", GROCERIES, "eating_out", EATING_OUT);

    @Test
    void aRuleWinsAndIsConfirmed() {
        MoneyCategoriser c =
                new MoneyCategoriser(List.of(new Rule("corner  bakery", null, null, null, TREATS)), WORDS, STARTERS);
        assertThat(c.place(ACCOUNT, -1_250, "CORNER BAKERY Card ··9010")).isEqualTo(new Placed(TREATS, true, By.RULE));
    }

    @Test
    void aRuleCanBeHeldToAnAmountRangeAndAnAccount() {
        MoneyCategoriser c =
                new MoneyCategoriser(List.of(new Rule("bakery", -2_000L, -1_000L, ACCOUNT, TREATS)), WORDS, STARTERS);
        assertThat(c.place(ACCOUNT, -1_250, "Corner bakery").categoryId()).isEqualTo(TREATS);
        assertThat(c.place(ACCOUNT, -500, "Corner bakery"))
                .as("out of range, so the starter word suggests")
                .isEqualTo(new Placed(EATING_OUT, false, By.WORD));
        assertThat(c.place(OTHER_ACCOUNT, -1_250, "Corner bakery").by()).isEqualTo(By.WORD);
    }

    @Test
    void starterWordsMatchWholeWordsAndOnlyOneWay() {
        MoneyCategoriser c = new MoneyCategoriser(List.of(), WORDS, STARTERS);
        assertThat(c.place(ACCOUNT, -4_000, "TOWN SUPERMARKET 12")).isEqualTo(new Placed(GROCERIES, false, By.WORD));
        assertThat(c.place(ACCOUNT, -4_000, "SUPERMARKETEERS")).isNull();
        assertThat(c.place(ACCOUNT, -4_000, "Supermarket cafe"))
                .as("two ways, so no suggestion")
                .isNull();
        assertThat(c.place(ACCOUNT, -4_000, null)).isNull();
    }

    @Test
    void anArchivedStarterSuggestsNothing() {
        MoneyCategoriser c = new MoneyCategoriser(List.of(), WORDS, Map.of("groceries", GROCERIES));
        assertThat(c.place(ACCOUNT, -800, "Bakery")).isNull();
    }
}
