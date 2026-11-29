package app.relentless.sync;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.sync.seams.ActiveKcalMethod;
import java.time.Duration;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;

/** Device active calories: records where shared, otherwise total minus basal (FR-DEV-06). */
class ActiveEnergyTest {

    private static final Duration DAY = Duration.ofDays(1);

    @Test
    void activeCalorieRecordsAreUsedWhereAnAppSharesThem() {
        assertThat(ActiveEnergy.work(512.0, 2900.0, OptionalDouble.of(2100), OptionalDouble.empty(), DAY))
                .isEqualTo(new ActiveEnergy.Result(512.0, ActiveKcalMethod.RECORDS));
    }

    @Test
    void otherwiseAWholeDayIsTotalMinusTheBmrRecord() {
        assertThat(ActiveEnergy.work(null, 2900.0, OptionalDouble.of(2100), OptionalDouble.of(1900), DAY))
                .isEqualTo(new ActiveEnergy.Result(800.0, ActiveKcalMethod.TOTAL_MINUS_BMR_RECORD));
    }

    @Test
    void theEnginesEstimateStandsInWithoutABmrRecord() {
        assertThat(ActiveEnergy.work(null, 2900.0, OptionalDouble.empty(), OptionalDouble.of(2000), DAY))
                .isEqualTo(new ActiveEnergy.Result(900.0, ActiveKcalMethod.TOTAL_MINUS_ESTIMATED_BMR));
    }

    @Test
    void partOfADayTakesOffOnlyThatPartsBasal() {
        // Noon: half the day's 2,000 basal is in the 1,300 total so far.
        assertThat(ActiveEnergy.work(
                        null, 1300.0, OptionalDouble.of(2000), OptionalDouble.empty(), Duration.ofHours(12)))
                .isEqualTo(new ActiveEnergy.Result(300.0, ActiveKcalMethod.TOTAL_MINUS_BMR_RECORD));
        // A 45-minute session: 62.5 kcal of basal.
        assertThat(ActiveEnergy.work(
                        null, 400.0, OptionalDouble.of(2000), OptionalDouble.empty(), Duration.ofMinutes(45)))
                .isEqualTo(new ActiveEnergy.Result(337.5, ActiveKcalMethod.TOTAL_MINUS_BMR_RECORD));
    }

    @Test
    void neverBelowZeroAndUnknownWithoutEnough() {
        assertThat(ActiveEnergy.work(null, 1500.0, OptionalDouble.of(2000), OptionalDouble.empty(), DAY))
                .isEqualTo(new ActiveEnergy.Result(0.0, ActiveKcalMethod.TOTAL_MINUS_BMR_RECORD));
        assertThat(ActiveEnergy.work(null, 2900.0, OptionalDouble.empty(), OptionalDouble.empty(), DAY))
                .isEqualTo(new ActiveEnergy.Result(null, ActiveKcalMethod.UNKNOWN));
        assertThat(ActiveEnergy.work(null, null, OptionalDouble.of(2000), OptionalDouble.empty(), DAY))
                .isEqualTo(new ActiveEnergy.Result(null, ActiveKcalMethod.UNKNOWN));
    }
}
