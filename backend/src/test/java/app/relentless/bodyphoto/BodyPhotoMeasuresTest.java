package app.relentless.bodyphoto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BodyPhotoMeasuresTest {

    private static final LocalDate DAY = LocalDate.of(2026, 3, 2);

    @Test
    void anEllipseWithEqualSidesIsACircle() {
        assertThat(BodyPhotoMeasures.ellipse(10, 10)).isCloseTo(Math.PI * 10, within(1e-9));
    }

    @Test
    void aChangeIsRealOnlyWhenBiggerThanItsUncertainty() {
        BodyFigures a = figures(BodyPose.FRONT, 0.170, 0.001);
        BodyFigures b = figures(BodyPose.FRONT, 0.165, 0.001);
        BodyFigures c = figures(BodyPose.FRONT, 0.1695, 0.001);

        BodyPhotosApi.BodyPhotoChange big = BodyPhotoMeasures.changes(a, b).getFirst();
        assertThat(big.percent()).isCloseTo(-2.94, within(0.01));
        assertThat(big.plusMinus()).isCloseTo(0.84, within(0.01));
        assertThat(big.real()).isTrue();
        assertThat(BodyPhotoMeasures.changes(a, c).getFirst().real()).isFalse();
    }

    @Test
    void withoutTapeTheProfileHeightScalesTheEllipse() {
        BodyPhotoMeasures.Pair pair = new BodyPhotoMeasures.Pair(
                DAY, figures(BodyPose.FRONT, 0.18, 0.001), figures(BodyPose.SIDE, 0.12, 0.001));

        BodyPhotosApi.BodyPhotoCircumference waist = BodyPhotoMeasures.circumferences(
                        pair, List.of(pair), List.of(), 180.0, 3)
                .getFirst();

        assertThat(waist.site()).isEqualTo("waist");
        assertThat(waist.calibrated()).isFalse();
        assertThat(waist.cm()).isCloseTo(180 * BodyPhotoMeasures.ellipse(0.18, 0.12), within(0.1));
        assertThat(waist.plusMinus()).isGreaterThan(waist.cm() * 0.05);
    }

    @Test
    void tapeMeasurementsNearAPairCalibrateLaterPhotos() {
        BodyPhotoMeasures.Pair first = new BodyPhotoMeasures.Pair(
                DAY, figures(BodyPose.FRONT, 0.18, 0.001), figures(BodyPose.SIDE, 0.12, 0.001));
        BodyPhotoMeasures.Pair later = new BodyPhotoMeasures.Pair(
                DAY.plusDays(28), figures(BodyPose.FRONT, 0.17, 0.001), figures(BodyPose.SIDE, 0.115, 0.001));
        double photo = BodyPhotoMeasures.ellipse(0.18, 0.12);
        // A tape two days after the first pair: 95.0 cm.
        List<BodyPhotoMeasures.Tape> tapes = List.of(new BodyPhotoMeasures.Tape("waist", DAY.plusDays(2), 95.0));

        BodyPhotosApi.BodyPhotoCircumference waist = BodyPhotoMeasures.circumferences(
                        later, List.of(first, later), tapes, 180.0, 3)
                .getFirst();

        assertThat(waist.calibrated()).isTrue();
        assertThat(waist.calibrationPairs()).isEqualTo(1);
        assertThat(waist.cm()).isCloseTo(95.0 / photo * BodyPhotoMeasures.ellipse(0.17, 0.115), within(0.1));
    }

    @Test
    void readsTapeInInchesAsCentimetres() {
        assertThat(BodyPhotoMeasures.toCm(new BigDecimal("40"), "in")).contains(101.6);
        assertThat(BodyPhotoMeasures.toCm(new BigDecimal("40"), "kg")).isEmpty();
    }

    @Test
    void aTapeMeasurementFurtherFromItsPhotosCalibratesLessSurely() {
        BodyPhotoMeasures.Pair pair = new BodyPhotoMeasures.Pair(
                DAY, figures(BodyPose.FRONT, 0.18, 0.001), figures(BodyPose.SIDE, 0.12, 0.001));

        BodyPhotosApi.BodyPhotoCircumference sameDay = BodyPhotoMeasures.circumferences(
                        pair, List.of(pair), List.of(new BodyPhotoMeasures.Tape("waist", DAY, 95.0)), 180.0, 3)
                .getFirst();
        BodyPhotosApi.BodyPhotoCircumference threeDays = BodyPhotoMeasures.circumferences(
                        pair,
                        List.of(pair),
                        List.of(new BodyPhotoMeasures.Tape("waist", DAY.minusDays(3), 95.0)),
                        180.0,
                        3)
                .getFirst();

        assertThat(threeDays.cm()).isEqualTo(sameDay.cm());
        assertThat(threeDays.plusMinus()).isGreaterThan(sameDay.plusMinus());
        assertThat(threeDays.plusMinus()).isGreaterThanOrEqualTo(95.0 * BodyPhotoMeasures.TAPE_DRIFT_PER_DAY * 3 - 0.1);
    }

    private static BodyFigures figures(BodyPose pose, double waist, double pm) {
        Map<String, BodyFigures.Level> levels = new LinkedHashMap<>();
        levels.put("waist", BodyFigures.Level.of(waist, pm));
        return new BodyFigures(
                BodyFigures.VERSION,
                pose,
                1000,
                levels,
                new BodyFigures.Frame(900, 1600, 720, 960, 1, 0, 0, 0, 1, 0),
                0.99,
                1.6,
                1.0,
                0.3,
                null);
    }

    @Test
    void aCameraAtAnotherHeightIsPointedOut() {
        BodyFigures earlier = figures(BodyPose.FRONT, 0.18, 0.001);
        BodyFigures same = withLegs(earlier, 1.62);
        BodyFigures lower = withLegs(earlier, 1.75);

        assertThat(BodyPhotoService.cameraHeight(earlier, same)).isEmpty();
        assertThat(BodyPhotoService.cameraHeight(earlier, lower))
                .hasValueSatisfying(p -> assertThat(p.advice()).contains("lower"));
    }

    private static BodyFigures withLegs(BodyFigures f, double legs) {
        return new BodyFigures(
                f.version(),
                f.pose(),
                f.heightPx(),
                f.levels(),
                f.frame(),
                f.presence(),
                legs,
                f.poseConfidence(),
                f.torsoShare(),
                f.heightEstimated());
    }
}
