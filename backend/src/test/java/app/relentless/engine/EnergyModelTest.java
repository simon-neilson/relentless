package app.relentless.engine;

import static app.relentless.engine.Days.closed;
import static app.relentless.engine.Days.day;
import static app.relentless.engine.Days.weighIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The whole model: out, balance and the smoothed deficit (SPEC §5.4). */
class EnergyModelTest {

    private final EnergyModel model = EnergyModel.standard();
    private final EngineParams params = TestParams.with("bmr.startKcal", 2000, "bmr.smoothingBeta", 1.0);

    @Test
    void balanceIsIntakeMinusEstimatedBmrPlusActive() {
        // No weigh-ins, so B = the prior, 2,000.
        Timeline timeline = model.run(
                new EngineInputs(List.of(closed(0, 2500, 400)), List.of(), BodyProfile.UNKNOWN), params, day(0));

        DayResult result = timeline.on(day(0));
        assertThat(result.bmr().estimate()).isEqualTo(2000);
        assertThat(result.out()).isEqualTo(2400);
        assertThat(result.balance()).isEqualTo(100);
        assertThat(result.partial()).isFalse();
    }

    @Test
    void smoothedDeficitIsTheMeanOfCompleteDaysInTheWindow() {
        List<DayInput> days = new ArrayList<>();
        for (int n = 0; n < 20; n++) {
            days.add(closed(n, 1500 + 10 * n, 0));
        }
        days.add(Days.open(20, 300, 0));
        Timeline timeline = model.run(new EngineInputs(days, List.of(), BodyProfile.UNKNOWN), params, day(20));

        // Days 7 to 19 are complete in the 14-day window ending on day 20; day 20 is open.
        double expected = 0;
        for (int n = 7; n < 20; n++) {
            expected += 1500 + 10 * n - 2000;
        }
        expected /= 13;
        DayResult today = timeline.on(day(20));
        assertThat(today.partial()).isTrue();
        assertThat(today.balance()).isEqualTo(-1700);
        assertThat(today.smoothedDays()).isEqualTo(13);
        assertThat(today.balanceSmoothed()).isCloseTo(expected, within(1e-9));
    }

    @Test
    void unloggedDaysHaveNoBalanceAndDontCount() {
        Timeline timeline = model.run(
                new EngineInputs(List.of(closed(0, 1800, 0), closed(3, 2200, 0)), List.of(), BodyProfile.UNKNOWN),
                params,
                day(3));

        assertThat(timeline.on(day(1)).status()).isEqualTo(DayStatus.UNLOGGED);
        assertThat(timeline.on(day(1)).balance()).isNull();
        assertThat(timeline.on(day(3)).smoothedDays()).isEqualTo(2);
        assertThat(timeline.on(day(3)).balanceSmoothed()).isEqualTo(0);
    }

    @Test
    void aDayWithOnlyTheWatchsDataHasNoIntakeAndNoBalance() {
        // Someone who doesn't log food: the watch's day closes on its own at the cut-off, but it says
        // nothing about what was eaten, so it's never read as 0 kcal eaten.
        Timeline timeline = model.run(
                new EngineInputs(
                        List.of(closed(0, 1800, 0), Days.deviceOnly(1, 500), closed(2, 2200, 0)),
                        List.of(),
                        BodyProfile.UNKNOWN),
                params,
                day(2));

        DayResult watchOnly = timeline.on(day(1));
        assertThat(watchOnly.status()).isEqualTo(DayStatus.CLOSED);
        assertThat(watchOnly.intakeKcal()).isNull();
        assertThat(watchOnly.activeKcal()).isEqualTo(500);
        assertThat(watchOnly.out()).isEqualTo(2500);
        assertThat(watchOnly.balance()).isNull();
        // The smoothed deficit is the food-logged days' alone: (−200 + 200) ÷ 2.
        assertThat(timeline.on(day(2)).smoothedDays()).isEqualTo(2);
        assertThat(timeline.on(day(2)).balanceSmoothed()).isEqualTo(0);
    }

    @Test
    void onlyDeviceDaysGiveNoBalanceAtAll() {
        List<DayInput> days = new ArrayList<>();
        for (int n = 0; n < 14; n++) {
            days.add(Days.deviceOnly(n, 400));
        }
        Timeline timeline = model.run(
                new EngineInputs(days, List.of(weighIn(0, 90), weighIn(13, 89)), BodyProfile.UNKNOWN), params, day(13));

        for (DayResult result : timeline.days().values()) {
            assertThat(result.intakeKcal()).isNull();
            assertThat(result.balance()).isNull();
            assertThat(result.balanceSmoothed()).isNull();
            assertThat(result.smoothedDays()).isZero();
            // Nothing observed, so the resting burn is the starting estimate, not held to the band.
            assertThat(result.bmr().estimate()).isEqualTo(2000);
            assertThat(result.bmr().coverage()).isZero();
            assertThat(result.bmr().held()).isFalse();
        }
    }

    @Test
    void aDayClosedByHandWithNothingLoggedIsAFastingDay() {
        Timeline timeline = model.run(
                new EngineInputs(List.of(Days.fasting(0, 300)), List.of(), BodyProfile.UNKNOWN), params, day(0));

        DayResult result = timeline.on(day(0));
        assertThat(result.intakeKcal()).isEqualTo(0);
        assertThat(result.balance()).isEqualTo(-2300);
        assertThat(result.balanceSmoothed()).isEqualTo(-2300);
    }

    @Test
    void aFastingDayCountsAsADayLoggedAtNothing() {
        // Between two weigh-ins it's a logged day with 0 eaten, not a missing one.
        Timeline timeline = model.run(
                new EngineInputs(
                        List.of(Days.fasting(0, 300)), List.of(weighIn(0, 90), weighIn(1, 90)), BodyProfile.UNKNOWN),
                params,
                day(1));

        BmrPoint point = timeline.on(day(1)).bmr();
        assertThat(point.daysUsed()).isEqualTo(1);
        assertThat(point.coverage()).isEqualTo(1);
        assertThat(point.meanIntake()).isZero();
        assertThat(point.observed()).isEqualTo(-300);
    }

    @Test
    void theActiveKcalSourceSettingPicksTheSource() {
        DayInput both = new DayInput(day(0), DayStatus.CLOSED, 2500.0, ProvenanceMix.NONE, 600.0, 450.0);
        DayInput loggedOnly = new DayInput(day(1), DayStatus.CLOSED, 2500.0, ProvenanceMix.NONE, null, 450.0);
        EngineInputs inputs = new EngineInputs(List.of(both, loggedOnly), List.of(), BodyProfile.UNKNOWN);

        Timeline whenAvailable =
                model.run(inputs, params.with(Map.of("activity.activeKcalSource", "deviceWhenAvailable")), day(1));
        assertThat(whenAvailable.on(day(0)).activeKcal()).isEqualTo(600);
        assertThat(whenAvailable.on(day(1)).activeKcal()).isEqualTo(450);

        Timeline device = model.run(inputs, params.with(Map.of("activity.activeKcalSource", "device")), day(1));
        assertThat(device.on(day(1)).activeKcal()).isNull();
        assertThat(device.on(day(1)).out()).isEqualTo(2000);

        Timeline logged = model.run(inputs, params.with(Map.of("activity.activeKcalSource", "logged")), day(1));
        assertThat(logged.on(day(0)).activeKcal()).isEqualTo(450);
    }

    @Test
    void addedCountsStepsSessionsAndDeviceWorkoutsOnceEachWithTheDeviceAsAFloor() {
        // Made-up figures. A phone-only day: steps outside the gym worth 360 kcal, and a gym session
        // the coach put at 405 active: 765, added.
        DayInput phoneOnly =
                new DayInput(day(0), DayStatus.CLOSED, 2500.0, ProvenanceMix.NONE, null, 405.0, 360.0, null, false);
        // A watch day: steps 300, the session 320, and a run the watch recorded on its own at 250:
        // 870, more than the watch's all-day 650, which already holds the same steps and run.
        DayInput watch =
                new DayInput(day(1), DayStatus.CLOSED, 2500.0, ProvenanceMix.NONE, 650.0, 320.0, 300.0, 250.0, false);
        // A quiet day the watch saw more of than the steps: its all-day figure is the floor.
        DayInput fidgety =
                new DayInput(day(2), DayStatus.CLOSED, 2500.0, ProvenanceMix.NONE, 500.0, null, 400.0, null, false);
        // An override is the figure, whatever else there is.
        DayInput overridden =
                new DayInput(day(3), DayStatus.CLOSED, 2500.0, ProvenanceMix.NONE, 500.0, 500.0, 400.0, null, true);
        EngineInputs inputs =
                new EngineInputs(List.of(phoneOnly, watch, fidgety, overridden), List.of(), BodyProfile.UNKNOWN);

        Timeline added = model.run(inputs, params, day(3));
        assertThat(params.activeKcalSource()).isEqualTo(ActiveKcalSource.ADDED);
        assertThat(added.on(day(0)).activeKcal()).isEqualTo(765);
        assertThat(added.on(day(1)).activeKcal()).isEqualTo(870);
        assertThat(added.on(day(2)).activeKcal()).isEqualTo(500);
        assertThat(added.on(day(3)).activeKcal()).isEqualTo(500);
        // The old name for adding up still reads.
        assertThat(ActiveKcalSource.fromSetting("combined")).isEqualTo(ActiveKcalSource.ADDED);
    }

    @Test
    void highestTakesTheLargestFigureWithoutAddingThemUp() {
        // Made-up figures.
        DayInput phoneOnly =
                new DayInput(day(0), DayStatus.CLOSED, 2500.0, ProvenanceMix.NONE, null, 300.0, 400.0, 300.0, false);
        DayInput watch =
                new DayInput(day(1), DayStatus.CLOSED, 2500.0, ProvenanceMix.NONE, 650.0, 320.0, 400.0, 70.0, false);
        // A long gym session the coach put above everything the watch and steps say.
        DayInput bigSession =
                new DayInput(day(2), DayStatus.CLOSED, 2500.0, ProvenanceMix.NONE, 300.0, 700.0, 400.0, 500.0, false);
        EngineInputs inputs = new EngineInputs(List.of(phoneOnly, watch, bigSession), List.of(), BodyProfile.UNKNOWN);

        Timeline highest = model.run(inputs, params.with(Map.of("activity.activeKcalSource", "highest")), day(2));

        assertThat(highest.on(day(0)).activeKcal()).isEqualTo(400);
        assertThat(highest.on(day(1)).activeKcal()).isEqualTo(650);
        assertThat(highest.on(day(2)).activeKcal()).isEqualTo(700);
    }

    @Test
    void stepsAreAFloorUnderEverySource() {
        // Made-up figures: 10,000 steps worth 400 kcal. Nothing logged, and a low device figure.
        DayInput stepsOnly =
                new DayInput(day(0), DayStatus.CLOSED, 2500.0, ProvenanceMix.NONE, null, null, 400.0, null, false);
        DayInput lowDevice =
                new DayInput(day(1), DayStatus.CLOSED, 2500.0, ProvenanceMix.NONE, 150.0, null, 400.0, null, false);
        // A gym session logged above the steps keeps its own figure.
        DayInput bigLog =
                new DayInput(day(2), DayStatus.CLOSED, 2500.0, ProvenanceMix.NONE, 150.0, 600.0, 400.0, 600.0, false);
        EngineInputs inputs = new EngineInputs(List.of(stepsOnly, lowDevice, bigLog), List.of(), BodyProfile.UNKNOWN);

        for (String source : List.of("added", "highest", "device", "logged", "deviceWhenAvailable")) {
            Timeline timeline = model.run(inputs, params.with(Map.of("activity.activeKcalSource", source)), day(2));
            assertThat(timeline.on(day(0)).activeKcal()).as(source).isEqualTo(400);
            assertThat(timeline.on(day(1)).activeKcal()).as(source).isGreaterThanOrEqualTo(400);
        }
        Timeline logged = model.run(inputs, params.with(Map.of("activity.activeKcalSource", "logged")), day(2));
        assertThat(logged.on(day(2)).activeKcal()).isEqualTo(600);
        Timeline device = model.run(inputs, params.with(Map.of("activity.activeKcalSource", "device")), day(2));
        assertThat(device.on(day(2)).activeKcal()).isEqualTo(400);
    }

    @Test
    void weighInsAndTrendAreOnTheTimeline() {
        Timeline timeline = model.run(
                new EngineInputs(List.of(), List.of(weighIn(0, 100), weighIn(1, 99)), BodyProfile.UNKNOWN),
                params,
                day(2));

        assertThat(timeline.on(day(1)).weighIn()).isEqualTo(99);
        assertThat(timeline.on(day(1)).trendWeight()).isCloseTo(99.9, within(1e-9));
        assertThat(timeline.on(day(2)).weighIn()).isNull();
        assertThat(timeline.on(day(2)).trendWeight()).isCloseTo(99.9, within(1e-9));
    }

    @Test
    void noDataGivesAnEmptyTimeline() {
        assertThat(model.run(new EngineInputs(List.of(), List.of(), BodyProfile.UNKNOWN), params, day(5))
                        .days())
                .isEmpty();
        assertThat(model.run(
                                new EngineInputs(List.of(DayInput.unlogged(day(1))), List.of(), BodyProfile.UNKNOWN),
                                params,
                                day(5))
                        .days())
                .isEmpty();
    }

    @Test
    void unknownMethodsAreRefused() {
        assertThatThrownBy(() -> model.trendMethod("median")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> model.run(
                        new EngineInputs(List.of(closed(0, 1, 1), closed(0, 2, 2)), List.of(), BodyProfile.UNKNOWN),
                        params,
                        day(0)))
                .hasMessageContaining("Two inputs");
    }

    @Test
    void theEarlierMethodDoesntReadATrendRestartAsAWeightChange() {
        // An old weigh-in of 90, then weigh-ins around 95 from day 18: the trend starts again on day 20.
        // Measured across the restart, the 5 kg jump would read as a surplus of about 1,800 kcal a day.
        List<DayInput> days = new ArrayList<>();
        for (int n = 0; n <= 27; n++) {
            days.add(closed(n, 2000, 0));
        }
        List<Reading> weighIns = new ArrayList<>(List.of(weighIn(0, 90)));
        for (int n = 18; n <= 27; n++) {
            weighIns.add(weighIn(n, 95));
        }
        Timeline timeline = model.run(
                new EngineInputs(days, weighIns, BodyProfile.UNKNOWN),
                params.with(Map.of("bmr.method", "windowed")),
                day(27));

        assertThat(timeline.on(day(20)).trendWeight()).isEqualTo(95);
        BmrPoint point = timeline.on(day(27)).bmr();
        assertThat(point.weightSource()).isEqualTo(BmrPoint.WeightSource.TREND);
        assertThat(point.periodFrom()).isEqualTo(day(20));
        assertThat(point.weightChange()).isCloseTo(0, within(1e-9));
    }

    @Test
    void anOldWeighInBeforeTheDaysItLooksBackOverIsntPartOfTheChange() {
        // The same weigh-ins, read by the default method: the ten around 95 are the change, 0 kg.
        // The old 90 is outside the 21 days, so the smoothed weight catching up from it never comes
        // into the sum.
        List<DayInput> days = new ArrayList<>();
        for (int n = 0; n <= 27; n++) {
            days.add(closed(n, 2000, 0));
        }
        List<Reading> weighIns = new ArrayList<>(List.of(weighIn(0, 90)));
        for (int n = 18; n <= 27; n++) {
            weighIns.add(weighIn(n, 95));
        }
        Timeline timeline = model.run(new EngineInputs(days, weighIns, BodyProfile.UNKNOWN), params, day(27));

        BmrPoint point = timeline.on(day(27)).bmr();
        assertThat(point.weightSource()).isEqualTo(BmrPoint.WeightSource.WEIGH_INS);
        assertThat(point.periodFrom()).isEqualTo(day(18));
        assertThat(point.weighIns()).isEqualTo(10);
        assertThat(point.weightChange()).isCloseTo(0, within(1e-9));
        assertThat(point.observed()).isCloseTo(2000, within(1e-9));
        // Days 18 to 20 still had the old 90 in reach. It's 5 kg from the next weigh-in, further than
        // a body goes in 18 days, so it's never read as a gain: day 18 has no two weigh-ins to read
        // a change along, and from day 19 the line runs through the 95s alone.
        assertThat(timeline.on(day(18)).bmr().gap()).isEqualTo(BmrPoint.Gap.JUMP);
        assertThat(timeline.on(day(19)).bmr().held()).isFalse();
        assertThat(timeline.on(day(19)).bmr().weightChange()).isCloseTo(0, within(1e-9));
        for (int n = 18; n <= 27; n++) {
            assertThat(timeline.on(day(n)).bmr().estimate()).as("day %s", n).isCloseTo(2000, within(1.0));
        }
    }

    @Test
    void theDefaultMethodReadsActualWeighIns() {
        assertThat(params.bmrMethod()).isEqualTo(EvidenceBmr.NAME);
        assertThat(model.bmrMethodNames()).containsExactlyInAnyOrder("evidence", "windowed");
    }
}
