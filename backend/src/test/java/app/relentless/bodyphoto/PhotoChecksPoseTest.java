package app.relentless.bodyphoto;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.bodyphoto.BodyPhotoProcessor.Vec;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** Finding a photo's pose from its landmarks (FR-PHOTO-11), on made-up landmarks. */
class PhotoChecksPoseTest {

    private static final Vec UP = new Vec(0, -1);

    /** Shoulders at y 200 and hips at y 520: a torso of 320 px, centred on x 500. */
    private static double[][] body(double shoulderHalf, double hipHalf, boolean leftOnRight) {
        double[][] p = new double[PoseLandmarker.LANDMARKS][2];
        double side = leftOnRight ? 1 : -1;
        p[BodyPhotoProcessor.LEFT_SHOULDER] = new double[] {500 + side * shoulderHalf, 200};
        p[BodyPhotoProcessor.RIGHT_SHOULDER] = new double[] {500 - side * shoulderHalf, 200};
        p[BodyPhotoProcessor.LEFT_HIP] = new double[] {500 + side * hipHalf, 520};
        p[BodyPhotoProcessor.RIGHT_HIP] = new double[] {500 - side * hipHalf, 520};
        return p;
    }

    private static float[] face(float logit) {
        float[] v = new float[PoseLandmarker.LANDMARKS];
        Arrays.fill(v, 5);
        for (int i = 0; i <= 8; i++) {
            v[i] = logit;
        }
        return v;
    }

    @Test
    void aBodyFacingTheCameraWithItsLeftOnTheRightIsAFrontPhoto() {
        assertThat(PhotoChecks.findPose(body(90, 70, true), face(4), UP).pose()).isEqualTo(BodyPose.FRONT);
    }

    @Test
    void aBodyWithItsLeftOnTheLeftIsABackPhoto() {
        assertThat(PhotoChecks.findPose(body(90, 70, false), face(0), UP).pose())
                .isEqualTo(BodyPose.BACK);
    }

    @Test
    void noFaceAtAllIsABackPhotoWhicheverWayTheModelLabelledTheShoulders() {
        assertThat(PhotoChecks.findPose(body(90, 70, true), face(-4), UP).pose())
                .isEqualTo(BodyPose.BACK);
    }

    @Test
    void narrowShouldersAndHipsAreASidePhoto() {
        assertThat(PhotoChecks.findPose(body(15, 10, true), face(4), UP).pose()).isEqualTo(BodyPose.SIDE);
    }

    @Test
    void aTiltedPhoneStillFindsTheFront() {
        // Up leans right: the across direction turns with it.
        Vec up = new Vec(0.2, -1).unit();
        assertThat(PhotoChecks.findPose(body(90, 70, true), face(4), up).pose()).isEqualTo(BodyPose.FRONT);
    }

    @Test
    void aClearPoseIsFullyTrusted() {
        assertThat(PhotoChecks.findPose(body(90, 70, true), face(4), UP).confidence())
                .isEqualTo(1.0);
        assertThat(PhotoChecks.findPose(body(15, 10, true), face(4), UP).confidence())
                .isEqualTo(1.0);
    }

    @Test
    void halfTurnedGetsTheLikelierPoseWithLessConfidence() {
        // Spans of about 0.26 of the torso: between side on and facing.
        PhotoChecks.PoseFinding found = PhotoChecks.findPose(body(46, 36, true), face(4), UP);

        assertThat(found.pose()).isEqualTo(BodyPose.FRONT);
        assertThat(found.confidence()).isGreaterThan(0.4).isLessThan(PhotoChecks.CLEAR);
    }

    @Test
    void shouldersAndHipsThatDisagreeAreAGuessAtHalfConfidence() {
        double[][] p = body(90, 70, true);
        p[BodyPhotoProcessor.LEFT_HIP][0] = 430;
        p[BodyPhotoProcessor.RIGHT_HIP][0] = 570;

        PhotoChecks.PoseFinding found = PhotoChecks.findPose(p, face(4), UP);

        assertThat(found.pose()).isEqualTo(BodyPose.FRONT);
        assertThat(found.confidence()).isEqualTo(0.5);
    }

    @Test
    void aClearFaceWithTheShouldersOfABackPhotoIsAGuessAtHalfConfidence() {
        PhotoChecks.PoseFinding found = PhotoChecks.findPose(body(90, 70, false), face(4), UP);

        assertThat(found.pose()).isEqualTo(BodyPose.FRONT);
        assertThat(found.confidence()).isEqualTo(0.5);
    }

    @Test
    void aChosenPoseStandsWithItsConfidence() {
        PhotoChecks.PoseFinding found = PhotoChecks.pose(body(46, 36, true), face(4), UP, BodyPose.BACK);

        assertThat(found.pose()).isEqualTo(BodyPose.BACK);
        assertThat(found.chosenInstead()).isNull();
        assertThat(found.confidence()).isLessThan(PhotoChecks.CLEAR);
    }

    @Test
    void aSidePhotoChosenAsFrontIsMeasuredAsSide() {
        PhotoChecks.PoseFinding found = PhotoChecks.pose(body(15, 10, true), face(4), UP, BodyPose.FRONT);

        assertThat(found.pose()).isEqualTo(BodyPose.SIDE);
        assertThat(found.chosenInstead()).isEqualTo(BodyPose.FRONT);
        assertThat(found.confidence()).isEqualTo(1.0);
    }

    @Test
    void aSlightlyTurnedSidePhotoChosenAsFrontStaysFrontWithLowConfidence() {
        // Spans of about 0.23 of the torso: more side than front, but not clearly enough to overrule.
        PhotoChecks.PoseFinding found = PhotoChecks.pose(body(42, 33, true), face(4), UP, BodyPose.FRONT);

        assertThat(found.pose()).isEqualTo(BodyPose.FRONT);
        assertThat(found.chosenInstead()).isNull();
        assertThat(found.confidence()).isCloseTo(0.34, org.assertj.core.api.Assertions.within(0.01));
    }
}
