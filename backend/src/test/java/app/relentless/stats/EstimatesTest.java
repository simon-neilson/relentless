package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import app.relentless.engine.BodyProfile;
import app.relentless.engine.Provenance;
import app.relentless.engine.Reading;
import app.relentless.logging.MeasurementTypeCatalog;
import app.relentless.stats.EstimateCatalog.Equation;
import app.relentless.user.Sex;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The estimates worked out from measurements (FR-MEAS-06 to FR-MEAS-08), with made-up figures. */
class EstimatesTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 28);
    private static final EstimateCatalog CATALOG = EstimateCatalog.standard();
    private static final Equation VISCERAL = CATALOG.find("visceralFat").orElseThrow();
    private static final Equation WAIST_TO_HEIGHT =
            CATALOG.find("waistToHeight").orElseThrow();
    private static final BodyProfile MAN_40 = new BodyProfile(LocalDate.of(1986, 6, 1), Sex.MALE, 185.0);
    private static final BodyProfile WOMAN_35 = new BodyProfile(LocalDate.of(1991, 3, 1), Sex.FEMALE, 165.0);

    private static Reading reading(LocalDate date, double value) {
        return new Reading(date, null, value, 0, Provenance.PRECISE);
    }

    private static Map<String, List<Reading>> tape(LocalDate waistDay, double waist, LocalDate thighDay, double thigh) {
        return Map.of(
                "waist_midpoint", List.of(reading(waistDay, waist)),
                "upper_thigh", List.of(reading(thighDay, thigh)));
    }

    @Test
    void mensEquationWithItsRange() {
        List<Estimates.Point> points = Estimates.compute(VISCERAL, MAN_40, tape(DAY, 99, DAY, 63.2), List.of(), 3);

        assertThat(points).hasSize(1);
        Estimates.Point p = points.getFirst();
        // 6 × 99 − 4.41 × 63.2 + 1.19 × 40 − 213.65
        assertThat(p.value()).isCloseTo(149.238, within(0.001));
        assertThat(p.low()).isCloseTo(36.238, within(0.001));
        assertThat(p.high()).isCloseTo(262.238, within(0.001));
        assertThat(p.terms()).extracting(Estimates.Term::input).containsExactly("waist_midpoint", "upper_thigh", "age");
        assertThat(p.cautions()).isEmpty();
    }

    @Test
    void womensEquationUsesBmiFromAWeighInNearby() {
        Map<String, List<Reading>> tape = tape(DAY, 80, DAY, 58);

        List<Estimates.Point> near =
                Estimates.compute(VISCERAL, WOMAN_35, tape, List.of(reading(DAY.minusDays(2), 65)), 3);
        List<Estimates.Point> far =
                Estimates.compute(VISCERAL, WOMAN_35, tape, List.of(reading(DAY.minusDays(4), 65)), 3);

        double bmi = 65 / (1.65 * 1.65);
        double expected = 2.15 * 80 - 3.63 * 58 + 1.46 * 35 + 6.22 * bmi - 92.713;
        assertThat(near).singleElement().satisfies(p -> {
            assertThat(p.value()).isCloseTo(expected, within(0.001));
            assertThat(p.high() - p.value()).isCloseTo(72, within(0.001));
        });
        assertThat(far)
                .as("no weigh-in within 3 days, so no BMI and no estimate")
                .isEmpty();
    }

    @Test
    void noEstimateUnlessBothMeasurementsAreFromTheSameDay() {
        Map<String, List<Reading>> tape = tape(DAY, 99, DAY.minusDays(1), 63.2);

        List<Estimates.Point> points = Estimates.compute(VISCERAL, MAN_40, tape, List.of(), 3);

        assertThat(points).isEmpty();
        Estimates.Needs needs = Estimates.needs(VISCERAL, MAN_40, tape, points, DAY);
        assertThat(needs.noDayWithAll()).isTrue();
        assertThat(needs.measurements()).isEmpty();
    }

    @Test
    void sayWhatsMissing() {
        BodyProfile noSex = new BodyProfile(LocalDate.of(1986, 6, 1), null, 185.0);
        Map<String, List<Reading>> waistOnly = Map.of("waist_midpoint", List.of(reading(DAY, 99)));

        assertThat(Estimates.compute(VISCERAL, noSex, tape(DAY, 99, DAY, 63.2), List.of(), 3))
                .isEmpty();
        Estimates.Needs needs = Estimates.needs(VISCERAL, noSex, waistOnly, List.of(), DAY);
        assertThat(needs.profile()).containsExactly("sex");
        assertThat(needs.measurements()).containsExactly("upper_thigh");
        assertThat(needs.noDayWithAll()).isFalse();
    }

    @Test
    void noEstimateBelowTheEquationsAge() {
        BodyProfile sixteen = new BodyProfile(LocalDate.of(2010, 1, 1), Sex.MALE, 175.0);

        assertThat(Estimates.compute(VISCERAL, sixteen, tape(DAY, 80, DAY, 55), List.of(), 3))
                .isEmpty();
        assertThat(Estimates.needs(VISCERAL, sixteen, tape(DAY, 80, DAY, 55), List.of(), DAY)
                        .underAge())
                .isTrue();
    }

    @Test
    void olderThanTheStudyIsShownWithANote() {
        BodyProfile eighty = new BodyProfile(LocalDate.of(1945, 1, 1), Sex.MALE, 175.0);

        assertThat(Estimates.compute(VISCERAL, eighty, tape(DAY, 99, DAY, 60), List.of(), 3))
                .singleElement()
                .satisfies(p -> assertThat(p.cautions()).containsExactly(Estimates.Caution.OUTSIDE_AGES));
    }

    @Test
    void neverBelowZero() {
        List<Estimates.Point> points = Estimates.compute(VISCERAL, MAN_40, tape(DAY, 60, DAY, 70), List.of(), 3);

        assertThat(points).singleElement().satisfies(p -> {
            assertThat(p.value()).isZero();
            assertThat(p.low()).isZero();
            assertThat(p.cautions()).containsExactly(Estimates.Caution.BELOW_ZERO);
        });
    }

    @Test
    void waistToHeight() {
        Map<String, List<Reading>> waist = Map.of("waist_midpoint", List.of(reading(DAY, 99)));

        assertThat(Estimates.compute(WAIST_TO_HEIGHT, MAN_40, waist, List.of(), 3))
                .singleElement()
                .satisfies(p -> {
                    assertThat(p.value()).isCloseTo(99 / 185.0, within(1e-9));
                    assertThat(p.low()).isNull();
                });
    }

    @Test
    void changeIsSplitIntoItsInputs() {
        Map<String, List<Reading>> tape = Map.of(
                "waist_midpoint", List.of(reading(DAY.minusDays(60), 104), reading(DAY, 99)),
                "upper_thigh", List.of(reading(DAY.minusDays(60), 62), reading(DAY, 63.2)));

        var change = EstimateService.change(Estimates.compute(VISCERAL, MAN_40, tape, List.of(), 3));

        assertThat(change).isNotNull();
        assertThat(change.drivers())
                .filteredOn(d -> d.input().equals("waist_midpoint"))
                .singleElement()
                .satisfies(d -> assertThat(d.contribution()).isCloseTo(-30, within(1e-9)));
        assertThat(change.drivers())
                .filteredOn(d -> d.input().equals("upper_thigh"))
                .singleElement()
                .satisfies(d -> assertThat(d.contribution()).isCloseTo(-4.41 * 1.2, within(1e-9)));
    }

    @Test
    void theEquationsNameSeededMeasurementTypes() {
        EstimateService.check(CATALOG, new MeasurementTypeCatalog());
        assertThat(VISCERAL.source()).contains("Samouda");
        assertThat(Metrics.isKnown("estimate.visceralFat")).isTrue();
        assertThat(Metrics.isKnown("estimate.nothing")).isFalse();
    }
}
