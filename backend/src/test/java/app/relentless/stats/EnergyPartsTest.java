package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import app.relentless.engine.DayInput;
import app.relentless.engine.DayStatus;
import app.relentless.engine.EngineParams;
import app.relentless.engine.ProvenanceMix;
import app.relentless.stats.ExplainApi.BreakdownPart;
import app.relentless.stats.source.DayItems.ActivityItem;
import app.relentless.stats.source.DayItems.FoodItem;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The breakdowns behind Today's energy figures (FR-TRD-08), with made-up figures. */
class EnergyPartsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 3, 10);

    // 8,000 steps at 80 kg: 8,000 × 0.0005 × 80 = 320 kcal.
    private static final ActivityItem WATCH_DAY =
            activity("Phone and watch", "HEALTH_CONNECT", "device_day", 450.0, 8000, null, null, null);
    private static final ActivityItem WATCH_RUN =
            activity("Running", "HEALTH_CONNECT", "running", null, null, 30.0, null, null);
    private static final ActivityItem GYM = activity("Push", "WORKOUT", "gym", 300.0, null, 60.0, 250.0, 300.0);
    private static final ActivityItem WALK = activity("Walk", "FORM", "walk", 100.0, null, 40.0, null, null);

    @Test
    void highestCountsTheLargestSourceOnly() {
        // Watch 450, steps 320, logged 400 (gym 300 + walk 100): the watch's 450 counts.
        EnergyParts.Active active = EnergyParts.active(
                input(450.0, 320.0, 400.0, 150.0), 8000.0, params("highest"), List.of(WATCH_DAY, WATCH_RUN, GYM, WALK));

        assertThat(active.parts())
                .extracting(BreakdownPart::label)
                .containsExactly("Steps", "Workouts and logged activity", "Push", "Walk", "Watch and phone", "Running");
        assertThat(part(active, "Steps").counted()).isFalse();
        assertThat(part(active, "Steps").value()).isEqualTo(320.0);
        assertThat(part(active, "Steps").detail()).isEqualTo("8,000 steps × 0.0005 kcal per step per kg × 80.0 kg");
        assertThat(part(active, "Workouts and logged activity").counted()).isFalse();
        assertThat(part(active, "Watch and phone").counted()).isTrue();
        assertThat(part(active, "Push").detail()).isEqualTo("Coach's estimate 300, watch 250: the larger counts");
        assertThat(part(active, "Push").level()).isEqualTo(1);
        assertThat(part(active, "Running").detail()).contains("already in the watch's day total");
        assertThat(active.summary()).contains("Highest").contains("so it's 450 kcal");
    }

    @Test
    void stepsAreAFloorUnderTheLoggedSource() {
        // Logged 300 is less than the steps' 320, so the steps count.
        EnergyParts.Active active =
                EnergyParts.active(input(null, 320.0, 300.0, 300.0), 8000.0, params("logged"), List.of(GYM));

        assertThat(part(active, "Steps").counted()).isTrue();
        assertThat(part(active, "Workouts and logged activity").counted()).isFalse();
        assertThat(part(active, "Push").counted()).isFalse();
        assertThat(active.summary()).contains("Logged").contains("320 kcal");
    }

    @Test
    void combinedAddsLoggedBeyondTheWatch() {
        // The larger of watch 450 and steps 320, plus the gym's 300 less the watch's own 250.
        EnergyParts.Active active = EnergyParts.active(
                input(450.0, 320.0, 300.0, 50.0), 8000.0, params("combined"), List.of(WATCH_DAY, GYM));

        assertThat(part(active, "Watch and phone").counted()).isTrue();
        assertThat(part(active, "Steps").counted()).isFalse();
        assertThat(part(active, "Workouts and logged activity").counted()).isTrue();
        assertThat(part(active, "Workouts and logged activity").detail()).startsWith("Counts 50 of 300 kcal");
        assertThat(active.summary()).contains("500 kcal");
    }

    @Test
    void anOverrideIsTheFigure() {
        DayInput overridden =
                new DayInput(DAY, DayStatus.OPEN, null, ProvenanceMix.NONE, 700.0, 700.0, 320.0, 700.0, true);

        EnergyParts.Active active = EnergyParts.active(overridden, 8000.0, params("highest"), List.of(GYM));

        assertThat(active.parts()).singleElement().satisfies(p -> {
            assertThat(p.label()).isEqualTo("Set by hand");
            assertThat(p.value()).isEqualTo(700.0);
        });
    }

    @Test
    void foodGoesMealByMealWithMacros() {
        List<BreakdownPart> parts = EnergyParts.food(List.of(
                new FoodItem("Oats", "BREAKFAST", null, 350.0, 12.0, 55.0, 8.0, null),
                new FoodItem("Coffee", "BREAKFAST", null, 50.0, 2.0, 4.0, 2.0, null),
                new FoodItem("Salad", "LUNCH", null, 500.0, 30.0, 20.0, 25.0, null)));

        assertThat(parts)
                .extracting(BreakdownPart::label)
                .containsExactly("Breakfast", "Oats", "Coffee", "Lunch", "Salad");
        assertThat(parts.get(0).value()).isEqualTo(400.0);
        assertThat(parts.get(0).detail()).isEqualTo("Protein 14 g · carbs 59 g · fat 10 g");
        assertThat(parts.get(1).level()).isEqualTo(1);
        assertThat(parts.get(1).counted()).isNull();
    }

    @Test
    void theDayShareBuildsUpFromMidnight() {
        ZoneId sydney = ZoneId.of("Australia/Sydney");
        Instant sixAm = DAY.atTime(6, 0).atZone(sydney).toInstant();

        assertThat(EnergyParts.dayShare(DAY, sydney, sixAm)).isCloseTo(0.25, within(0.001));
        assertThat(EnergyParts.dayShare(DAY.minusDays(1), sydney, sixAm)).isEqualTo(1);
        assertThat(EnergyParts.dayShare(DAY.plusDays(1), sydney, sixAm)).isEqualTo(0);
    }

    private static BreakdownPart part(EnergyParts.Active active, String label) {
        return active.parts().stream()
                .filter(p -> p.label().equals(label))
                .findFirst()
                .orElseThrow();
    }

    private static DayInput input(Double device, Double steps, Double logged, Double loggedBeyondWatch) {
        return new DayInput(
                DAY, DayStatus.OPEN, null, ProvenanceMix.NONE, device, logged, steps, loggedBeyondWatch, false);
    }

    private static EngineParams params(String source) {
        return StepsKcalTest.params().with(Map.of("activity.activeKcalSource", source));
    }

    private static ActivityItem activity(
            String description,
            String source,
            String type,
            Double kcal,
            Integer steps,
            Double minutes,
            Double watch,
            Double coach) {
        return new ActivityItem(description, source, type, null, kcal, steps, minutes, watch, coach, null);
    }
}
