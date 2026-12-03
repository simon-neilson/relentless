package app.relentless.ai;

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

/**
 * The log day's entries in the assistant's turn note, so it can update one (FR-FOOD-10), and those
 * removed, so it doesn't go by what the conversation said about them.
 */
class DayLogNoteTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);
    private final PromptAssembler prompts = new PromptAssembler(null, null, null, null);

    @Test
    void listsFoodAndHandLoggedActivityWithIds() {
        UUID chips = UUID.randomUUID();
        UUID walk = UUID.randomUUID();
        String note = prompts.dayLog(
                DAY,
                List.of(
                        food(chips, "80 g potato chips <crunchy>", false),
                        activity(walk, "Walk", EntrySource.CHAT),
                        activity(UUID.randomUUID(), "Steps", EntrySource.HEALTH_CONNECT)));

        assertThat(note)
                .contains("<day_log date=\"2026-12-01\">")
                .contains(PromptAssembler.DAY_LOG_NOW)
                .contains("13:05 snack | 80 g potato chips &lt;crunchy&gt; | 80 g | 430 kcal | id " + chips)
                .contains("activity | Walk | 30 min | id " + walk)
                .doesNotContain("Steps")
                .doesNotContain("<removed>");
    }

    @Test
    void removedEntriesAreListedApartSoNothingIsTiedToThem() {
        UUID toast = UUID.randomUUID();
        UUID shake = UUID.randomUUID();
        String note = prompts.dayLog(
                DAY, List.of(food(toast, "2 slices toast", false), food(shake, "Shake with ice cream", true)));

        String current = note.substring(0, note.indexOf("<removed>"));
        String removed = note.substring(note.indexOf("<removed>"), note.indexOf("</removed>"));
        assertThat(current).contains("2 slices toast").doesNotContain("Shake with ice cream");
        assertThat(removed)
                .contains(PromptAssembler.REMOVED_NOW)
                .contains("Shake with ice cream | 80 g | 430 kcal | id " + shake);
    }

    @Test
    void anEmptyDayStillSaysSoAndListsWhatWasRemoved() {
        UUID shake = UUID.randomUUID();
        String note = prompts.dayLog(DAY, List.of(food(shake, "Shake with ice cream", true)));

        assertThat(note)
                .contains(PromptAssembler.DAY_LOG_NOW)
                .contains("Nothing logged yet.")
                .contains("<removed>")
                .contains("id " + shake)
                .endsWith("</day_log>");
    }

    @Test
    void anEmptyDayWithNothingRemovedSaysNothingIsLogged() {
        assertThat(prompts.dayLog(DAY, List.of()))
                .contains("Nothing logged yet.")
                .doesNotContain("<removed>");
    }

    private static EntriesApi.Entry food(UUID id, String description, boolean deleted) {
        return new EntriesApi.Entry(
                id,
                EntryKind.FOOD,
                DAY,
                LocalTime.of(13, 5),
                description,
                EntrySource.CHAT,
                null,
                null,
                List.of(),
                deleted,
                false,
                Instant.EPOCH,
                new EntriesApi.FoodFields(
                        MealSlot.SNACK,
                        new BigDecimal("80.0"),
                        "g",
                        new BigDecimal("430.4"),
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

    private static EntriesApi.Entry activity(UUID id, String description, EntrySource source) {
        return new EntriesApi.Entry(
                id,
                EntryKind.ACTIVITY,
                DAY,
                null,
                description,
                source,
                null,
                null,
                List.of(),
                false,
                false,
                Instant.EPOCH,
                null,
                new EntriesApi.ActivityView("walk", new BigDecimal("30"), null, null, null, null, null, null, null),
                null);
    }
}
