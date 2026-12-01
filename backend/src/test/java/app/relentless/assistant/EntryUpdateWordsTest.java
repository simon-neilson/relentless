package app.relentless.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntrySource;
import app.relentless.logging.MealSlot;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** How an update to an entry already logged reads, on the card and in the entry (FR-FOOD-10). */
class EntryUpdateWordsTest {

    private static final UUID ID = UUID.randomUUID();

    @Test
    void moreOfTheSameSaysTheAmountsAndTheExtraEnergy() {
        EntriesApi.Entry before = food("80 g potato chips", "80", "g", "430");
        EntriesApi.Entry after = food("100 g potato chips", "100", "g", "538");

        assertThat(AssistantTools.changes(List.of(before), List.of(after)))
                .isEqualTo("potato chips 80 g → 100 g (+108 kcal)");
    }

    @Test
    void lessSaysTheEnergyGoingDown() {
        EntriesApi.Entry before = food("Rice", "300", "g", "390");
        EntriesApi.Entry after = food("Rice", "200", "g", "260");

        assertThat(AssistantTools.changes(List.of(before), List.of(after))).isEqualTo("Rice 300 g → 200 g (−130 kcal)");
    }

    @Test
    void onlyTheNumbersChangingSaysTheEnergy() {
        EntriesApi.Entry before = food("Latte", "1", null, "120");
        EntriesApi.Entry after = food("Latte", "1", null, "90");

        assertThat(AssistantTools.changes(List.of(before), List.of(after))).isEqualTo("Latte 120 → 90 kcal");
    }

    @Test
    void theDescriptionKeepsUpWithTheAmount() {
        assertThat(AssistantTools.withNewAmount(
                        food("80g potato chips", "80", "g", "430"), new BigDecimal("100"), null))
                .isEqualTo("100 g potato chips");
        assertThat(AssistantTools.withNewAmount(
                        food("Potato chips, 80 g", "80", "g", "430"), new BigDecimal("100"), "g"))
                .isEqualTo("Potato chips, 100 g");
    }

    @Test
    void aDescriptionWithoutTheAmountStaysAsItIs() {
        assertThat(AssistantTools.withNewAmount(food("Potato chips", "80", "g", "430"), new BigDecimal("100"), null))
                .isNull();
        // 180 g isn't 80 g.
        assertThat(AssistantTools.withNewAmount(food("180 g chips", "80", "g", "430"), new BigDecimal("100"), null))
                .isNull();
    }

    @Test
    void amountsComeOutOfTheName() {
        assertThat(AssistantTools.withoutAmounts("80 g of potato chips", "80 g", "100 g"))
                .isEqualTo("potato chips");
        assertThat(AssistantTools.withoutAmounts("100 g", "80 g", "100 g")).isEqualTo("100 g");
    }

    static EntriesApi.Entry food(String description, String quantity, String unit, String kcal) {
        return new EntriesApi.Entry(
                ID,
                EntryKind.FOOD,
                LocalDate.of(2026, 12, 1),
                LocalTime.of(13, 5),
                description,
                EntrySource.CHAT,
                null,
                null,
                List.of(),
                false,
                false,
                Instant.EPOCH,
                new EntriesApi.FoodFields(
                        MealSlot.SNACK,
                        new BigDecimal(quantity),
                        unit,
                        new BigDecimal(kcal),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null),
                null,
                null);
    }
}
