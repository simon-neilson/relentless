package app.relentless.bodyphoto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
        assertThat(PhotoChecks.findPose(body(90, 70, true), face(4), UP)).isEqualTo(BodyPose.FRONT);
    }

    @Test
    void aBodyWithItsLeftOnTheLeftIsABackPhoto() {
        assertThat(PhotoChecks.findPose(body(90, 70, false), face(0), UP)).isEqualTo(BodyPose.BACK);
    }

    @Test
    void noFaceAtAllIsABackPhotoWhicheverWayTheModelLabelledTheShoulders() {
        assertThat(PhotoChecks.findPose(body(90, 70, true), face(-4), UP)).isEqualTo(BodyPose.BACK);
    }

    @Test
    void narrowShouldersAndHipsAreASidePhoto() {
        assertThat(PhotoChecks.findPose(body(15, 10, true), face(4), UP)).isEqualTo(BodyPose.SIDE);
    }

    @Test
    void aTiltedPhoneStillFindsTheFront() {
        // Up leans right: the across direction turns with it.
        Vec up = new Vec(0.2, -1).unit();
        assertThat(PhotoChecks.findPose(body(90, 70, true), face(4), up)).isEqualTo(BodyPose.FRONT);
    }

    @Test
    void halfTurnedIsRefusedRatherThanGuessed() {
        assertThatThrownBy(() -> PhotoChecks.findPose(body(45, 35, true), face(4), UP))
                .isInstanceOfSatisfying(
                        BodyPhotoProcessor.Unusable.class,
                        e -> assertThat(e.reason()).isEqualTo("UNCLEAR_POSE"));
    }

    @Test
    void shouldersAndHipsThatDisagreeAreRefused() {
        double[][] p = body(90, 70, true);
        p[BodyPhotoProcessor.LEFT_HIP][0] = 430;
        p[BodyPhotoProcessor.RIGHT_HIP][0] = 570;
        assertThatThrownBy(() -> PhotoChecks.findPose(p, face(4), UP))
                .isInstanceOfSatisfying(
                        BodyPhotoProcessor.Unusable.class,
                        e -> assertThat(e.reason()).isEqualTo("UNCLEAR_POSE"));
    }

    @Test
    void aClearFaceWithTheShouldersOfABackPhotoIsRefused() {
        assertThatThrownBy(() -> PhotoChecks.findPose(body(90, 70, false), face(4), UP))
                .isInstanceOfSatisfying(
                        BodyPhotoProcessor.Unusable.class,
                        e -> assertThat(e.reason()).isEqualTo("UNCLEAR_POSE"));
    }
}
