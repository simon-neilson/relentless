package app.relentless.imports;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.drafts.DraftService.NewItem;
import app.relentless.logging.EntriesApi.ActivityFields;
import app.relentless.logging.EntriesApi.Entry;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntriesApi.FoodFields;
import app.relentless.logging.EntriesApi.MeasurementFields;
import app.relentless.logging.EntriesApi.MeasurementView;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntrySource;
import app.relentless.logging.MealSlot;
import app.relentless.logging.Provenance;
import app.relentless.logging.ValueKind;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** An import fitted around what's already logged (FR-BACK-06), with made-up figures. */
class ReconcilerTest {

    private static final LocalDate MAR_3 = LocalDate.of(2025, 3, 3);
    private static final LocalDate MAR_4 = LocalDate.of(2025, 3, 4);
    private static final LocalDate MAR_5 = LocalDate.of(2025, 3, 5);

    @Test
    void theSameReadingIsLeftOutAndADifferentOneReplacesWhatsLogged() {
        List<NewItem> file = List.of(
                reading(MAR_3, "weight", "92.4"), reading(MAR_4, "weight", "92.1"), reading(MAR_5, "weight", "91.8"));
        Entry agrees = logged(MAR_3, "weight", "kg", "92.5");
        Entry differs = logged(MAR_4, "weight", "kg", "93.0");

        Reconciler.Result result = Reconciler.reconcile(file, List.of(agrees, differs));

        assertThat(result.items()).extracting(i -> i.entry().occurredOn()).containsExactly(MAR_4, MAR_5);
        assertThat(result.items().getFirst().replaces()).containsExactly(differs.id());
        assertThat(result.items().get(1).replaces()).isEmpty();
        assertThat(result.notes())
                .containsExactly(
                        "1 weight reading was left out because that day already has it.",
                        "1 weight reading from the file replaces a different one already logged, which is hidden"
                                + " when saved and comes back with Undo: 4 Mar 2025 (93 kg becomes 92.1).");
    }

    @Test
    void theLargerFoodTotalWinsAndOnlyTheDifferenceComesIn() {
        List<NewItem> file =
                List.of(total(MAR_3, 2000, 160, 200), total(MAR_4, 2400, 150, 250), total(MAR_5, 1900, 170, 150));
        // More already logged on the 3rd, less on the 4th, nothing on the 5th.
        List<Entry> logged = List.of(food(MAR_3, 2100), food(MAR_4, 600));

        Reconciler.Result result = Reconciler.reconcile(file, logged);

        assertThat(result.items()).extracting(i -> i.entry().occurredOn()).containsExactlyInAnyOrder(MAR_4, MAR_5);
        EntryInput rest = result.items().stream()
                .filter(i -> i.entry().occurredOn().equals(MAR_4))
                .findFirst()
                .orElseThrow()
                .entry();
        assertThat(rest.description()).isEqualTo(Reconciler.REMAINDER);
        assertThat(rest.food().kcal()).isEqualByComparingTo("1800");
        // Three quarters of the day's macros.
        assertThat(rest.food().proteinG()).isEqualByComparingTo("112.5");
        assertThat(rest.food().carbsG()).isEqualByComparingTo("187.5");
        assertThat(rest.food().sugarG()).isNull();
        assertThat(rest.assumptions().getFirst())
                .isEqualTo("The file's total was 2,400 kcal and 600 kcal was already logged, so this is the other"
                        + " 1,800 kcal.");
        assertThat(result.notes())
                .containsExactly(
                        "1 day's food was left out because more was already logged that day.",
                        "1 day already had less food logged than the file's total, so only the difference comes in.");
    }

    @Test
    void aWorkoutMarkGivesWayToAGymSession() {
        List<NewItem> file = List.of(workout(MAR_3), workout(MAR_4));
        Entry session = new Entry(
                UUID.randomUUID(),
                EntryKind.ACTIVITY,
                MAR_4,
                null,
                "Upper body",
                EntrySource.WORKOUT,
                null,
                null,
                List.of(),
                false,
                false,
                Instant.EPOCH,
                null,
                null,
                null);

        Reconciler.Result result = Reconciler.reconcile(file, List.of(session));

        assertThat(result.items()).extracting(i -> i.entry().occurredOn()).containsExactly(MAR_3);
        assertThat(result.notes())
                .containsExactly("1 Workout mark was left out because a gym session is already logged that day.");
    }

    @Test
    void nothingLoggedLeavesTheFileAsItIs() {
        List<NewItem> file = List.of(total(MAR_3, 2000, 160, 200), reading(MAR_3, "waist", "98"));

        Reconciler.Result result = Reconciler.reconcile(file, List.of());

        assertThat(result.items()).isEqualTo(file);
        assertThat(result.notes()).isEmpty();
    }

    private static NewItem reading(LocalDate day, String type, String value) {
        return new NewItem(
                new EntryInput(
                        EntryKind.MEASUREMENT,
                        day,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        new MeasurementFields(type, new BigDecimal(value), null, null, null, null)),
                "import:" + day,
                null);
    }

    private static NewItem total(LocalDate day, int kcal, int protein, int carbs) {
        return new NewItem(
                new EntryInput(
                        EntryKind.FOOD,
                        day,
                        null,
                        "Daily total (imported)",
                        Provenance.PRECISE,
                        null,
                        null,
                        new FoodFields(
                                MealSlot.SNACK,
                                null,
                                null,
                                BigDecimal.valueOf(kcal),
                                BigDecimal.valueOf(protein),
                                BigDecimal.valueOf(carbs),
                                null,
                                null,
                                null,
                                null,
                                null),
                        null,
                        null),
                "import:" + day,
                null);
    }

    private static NewItem workout(LocalDate day) {
        return new NewItem(
                new EntryInput(
                        EntryKind.ACTIVITY,
                        day,
                        null,
                        "Workout (imported)",
                        null,
                        null,
                        null,
                        null,
                        new ActivityFields("workout", null, null, null, null, null),
                        null),
                "import:" + day,
                null);
    }

    private static Entry logged(LocalDate day, String type, String unit, String value) {
        return new Entry(
                UUID.randomUUID(),
                EntryKind.MEASUREMENT,
                day,
                null,
                type,
                EntrySource.HEALTH_CONNECT,
                null,
                null,
                List.of(),
                false,
                false,
                Instant.EPOCH,
                null,
                null,
                new MeasurementView(
                        type, type, unit, ValueKind.NUMBER, new BigDecimal(value), null, null, null, 1, null, null));
    }

    private static Entry food(LocalDate day, int kcal) {
        return new Entry(
                UUID.randomUUID(),
                EntryKind.FOOD,
                day,
                null,
                "Logged in the app",
                EntrySource.CHAT,
                null,
                null,
                List.of(),
                false,
                false,
                Instant.EPOCH,
                new FoodFields(null, null, null, BigDecimal.valueOf(kcal), null, null, null, null, null, null, null),
                null,
                null);
    }
}
