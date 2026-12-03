package app.relentless.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import app.relentless.user.Sex;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class MifflinStJeorTest {

    private static final LocalDate ON = LocalDate.of(2026, 6, 15);

    @Test
    void maleAndFemale() {
        // 10 × 100 + 6.25 × 180 − 5 × 40 + 5 = 1930
        BodyProfile male = new BodyProfile(LocalDate.of(1986, 1, 1), Sex.MALE, 180.0);
        assertThat(MifflinStJeor.kcal(male, 100.0, ON)).isCloseTo(1930, within(1e-9));

        // 10 × 70 + 6.25 × 165 − 5 × 40 − 161 = 1370.25
        BodyProfile female = new BodyProfile(LocalDate.of(1986, 1, 1), Sex.FEMALE, 165.0);
        assertThat(MifflinStJeor.kcal(female, 70.0, ON)).isCloseTo(1370.25, within(1e-9));
    }

    @Test
    void ageIsWholeYearsOnTheDay() {
        BodyProfile profile = new BodyProfile(LocalDate.of(1986, 6, 16), Sex.MALE, 180.0);
        // 39 the day before the 40th birthday
        assertThat(MifflinStJeor.kcal(profile, 100.0, ON)).isCloseTo(1935, within(1e-9));
    }

    @Test
    void missingFactsGiveNoEstimate() {
        assertThat(MifflinStJeor.kcal(BodyProfile.UNKNOWN, 100.0, ON)).isNull();
        BodyProfile profile = new BodyProfile(LocalDate.of(1986, 1, 1), Sex.MALE, 180.0);
        assertThat(MifflinStJeor.kcal(profile, null, ON)).isNull();
    }

    @Test
    void priorPrefersTheStartingEstimateAndOtherwiseScalesMifflin() {
        BodyProfile profile = new BodyProfile(LocalDate.of(1986, 1, 1), Sex.MALE, 180.0);

        Prior start = Prior.on(ON, 100.0, profile, TestParams.with("bmr.startKcal", 2200));
        // Set by hand, it's worked out from no weight at all.
        assertThat(start).isEqualTo(new Prior(2200, Prior.Source.START_KCAL, null));

        Prior scaled = Prior.on(ON, 100.0, profile, TestParams.with("bmr.priorFactor", 1.2));
        assertThat(scaled.kcal()).isCloseTo(1930 * 1.2, within(1e-9));
        assertThat(scaled.source()).isEqualTo(Prior.Source.MIFFLIN_ST_JEOR);
        // A bare weight is the trend's; one read from weigh-ins says which.
        assertThat(scaled.weight()).isEqualTo(new Prior.Weight(100.0, null, null));
        assertThat(scaled.weight().fromWeighIns()).isFalse();
        Prior.Weight week = new Prior.Weight(100.0, ON.minusDays(6), ON);
        assertThat(Prior.on(ON, week, profile, TestParams.defaults()).weight()).isEqualTo(week);
        assertThat(week.fromWeighIns()).isTrue();

        assertThat(Prior.on(ON, 100.0, BodyProfile.UNKNOWN, TestParams.defaults()))
                .isNull();
    }
}
