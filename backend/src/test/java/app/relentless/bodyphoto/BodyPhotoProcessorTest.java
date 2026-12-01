package app.relentless.bodyphoto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class BodyPhotoProcessorTest {

    private final BodyPhotoProcessor processor = new BodyPhotoProcessor(new FakeLandmarker());

    private BodyPhotoProcessor.Result process(BufferedImage image) {
        return processor.process(
                SyntheticBody.pixels(image), image.getWidth(), image.getHeight(), BodyPose.FRONT, 1750.0);
    }

    @Test
    void measuresTheWaistAsAShareOfHeight() {
        BodyPhotoProcessor.Result result = process(SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.085));

        BodyFigures f = result.figures();
        assertThat(f.heightPx()).isCloseTo(1300, within(15.0));
        assertThat(f.levels().get("waist").ratio()).isCloseTo(0.17, within(0.006));
        assertThat(f.levels().get("waist").plusMinus()).isGreaterThan(0).isLessThan(0.01);
        assertThat(f.levels().get("hips").ratio()).isCloseTo(0.22, within(0.01));
    }

    @Test
    void theSameBodyFurtherAwayMeasuresTheSame() {
        BodyFigures near =
                process(SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.085)).figures();
        BodyFigures far =
                process(SyntheticBody.draw(1200, 1600, 560, 400, 1000, 0.085)).figures();

        for (String level : new String[] {"waist", "hips", "chest", "thigh"}) {
            double a = near.levels().get(level).ratio();
            double b = far.levels().get(level).ratio();
            assertThat(Math.abs(b / a - 1)).as(level).isLessThan(0.02);
        }
    }

    @Test
    void aNarrowerWaistIsARealChange() {
        BodyFigures before =
                process(SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.085)).figures();
        BodyFigures after =
                process(SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.075)).figures();

        BodyPhotosApi.BodyPhotoChange waist = BodyPhotoMeasures.changes(before, after).stream()
                .filter(c -> c.level().equals("waist"))
                .findFirst()
                .orElseThrow();
        assertThat(waist.percent()).isCloseTo(-11.8, within(2.0));
        assertThat(waist.real()).isTrue();
        BodyPhotosApi.BodyPhotoChange hips = BodyPhotoMeasures.changes(before, after).stream()
                .filter(c -> c.level().equals("hips"))
                .findFirst()
                .orElseThrow();
        assertThat(hips.real()).isFalse();
    }

    @Test
    void keepsOnlyTheBodyBelowTheNeckInAStandardFrame() throws IOException {
        BodyPhotoProcessor.Result result = process(SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.085));

        BufferedImage out = ImageIO.read(new ByteArrayInputStream(result.png()));
        assertThat(out.getWidth()).isEqualTo(BodyPhotoProcessor.OUT_WIDTH);
        assertThat(out.getHeight()).isEqualTo(BodyPhotoProcessor.OUT_HEIGHT);
        assertThat(out.getColorModel().hasAlpha()).isTrue();
        assertThat(out.getColorModel().getNumColorComponents()).isEqualTo(1);
        int shoulderY = (int) (BodyPhotoProcessor.SHOULDER_LINE * out.getHeight());
        int centre = out.getWidth() / 2;
        // The head is gone: nothing above the neck.
        for (int y = 0; y < shoulderY - 60; y++) {
            for (int x = 0; x < out.getWidth(); x++) {
                assertThat(alpha(out, x, y)).as("(%d, %d)", x, y).isZero();
            }
        }
        // The torso is there, and the background around it isn't.
        assertThat(alpha(out, centre, shoulderY + 100)).isEqualTo(255);
        assertThat(alpha(out, 5, shoulderY + 100)).isZero();
    }

    @Test
    void clearsTheOriginalPixels() {
        BufferedImage image = SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.085);
        int[] pixels = SyntheticBody.pixels(image);

        processor.process(pixels, image.getWidth(), image.getHeight(), BodyPose.FRONT, null);

        assertThat(Arrays.stream(pixels).allMatch(p -> p == 0)).isTrue();
    }

    @Test
    void refusesAPhotoWithNoBody() {
        BufferedImage empty = new BufferedImage(900, 1600, BufferedImage.TYPE_INT_RGB);

        assertThatThrownBy(() -> process(empty))
                .isInstanceOfSatisfying(
                        BodyPhotoProcessor.Unusable.class,
                        e -> assertThat(e.reason()).isEqualTo("NO_BODY"));
    }

    @Test
    void feetOutOfFrameAreMeasuredAgainstTheTorsoWithAWiderPlusMinus() {
        BodyFigures whole =
                process(SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.085)).figures();
        BodyPhotoProcessor.Result cut = process(SyntheticBody.draw(1200, 1300, 600, 150, 1300, 0.085));

        BodyFigures f = cut.figures();
        assertThat(f.heightEstimated()).isTrue();
        assertThat(f.torsoShare()).isNull();
        assertThat(whole.heightEstimated()).isNull();
        assertThat(whole.torsoShare()).isCloseTo(0.32, within(0.02));
        BodyFigures.Level waist = f.levels().get("waist");
        assertThat(waist.ratio()).isNotNull();
        assertThat(waist.plusMinus())
                .isGreaterThanOrEqualTo(BodyPhotoProcessor.TYPICAL_TORSO_SPREAD * waist.ratio() * 0.99);
        assertThat(cut.advice()).extracting(BodyPhotoProcessor.Advice::code).containsExactly("PARTLY_IN_FRAME");
        assertThat(cut.advice().getFirst().text()).contains("feet are out of frame");
    }

    @Test
    void theirOwnTorsoShareNarrowsThePlusMinus() {
        BufferedImage cut = SyntheticBody.draw(1200, 1300, 600, 150, 1300, 0.085);

        double typical = processor
                .process(SyntheticBody.pixels(cut), 1200, 1300, BodyPose.FRONT, 1750.0, null)
                .figures()
                .levels()
                .get("waist")
                .plusMinus();
        double own = processor
                .process(SyntheticBody.pixels(cut), 1200, 1300, BodyPose.FRONT, 1750.0, 0.32)
                .figures()
                .levels()
                .get("waist")
                .plusMinus();

        assertThat(own).isLessThan(typical);
    }

    @Test
    void aHeadOutOfFrameIsMeasuredToo() {
        BodyPhotoProcessor.Result cut = process(SyntheticBody.draw(1200, 1600, 600, -60, 1300, 0.085));

        assertThat(cut.figures().heightEstimated()).isTrue();
        assertThat(cut.figures().levels().get("waist").ratio()).isNotNull();
        assertThat(cut.advice()).extracting(BodyPhotoProcessor.Advice::code).contains("PARTLY_IN_FRAME");
    }

    @Test
    void aBodyFarAwayIsMeasuredAsTheSameShape() {
        BodyFigures near =
                process(SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.085)).figures();
        BodyPhotoProcessor.Result far = process(SyntheticBody.draw(1200, 1600, 600, 600, 500, 0.085));

        double a = near.levels().get("waist").ratio();
        double b = far.figures().levels().get("waist").ratio();
        assertThat(Math.abs(b / a - 1)).isLessThan(0.05);
        assertThat(far.advice()).isEmpty();
    }

    @Test
    void refusesABodyTooSmallToMeasure() {
        BufferedImage tiny = SyntheticBody.draw(1200, 1600, 600, 600, 250, 0.085);

        assertThatThrownBy(() -> process(tiny))
                .isInstanceOfSatisfying(
                        BodyPhotoProcessor.Unusable.class,
                        e -> assertThat(e.reason()).isEqualTo("TOO_FAR"));
    }

    private static int alpha(BufferedImage image, int x, int y) {
        return image.getRaster().getSample(x, y, 1);
    }

    @Test
    void aSidePhotoChosenAsFrontIsSavedAsSide() {
        FakeLandmarker.turn = 0.15;
        try {
            BodyPhotoProcessor.Result result = process(SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.085));

            assertThat(result.figures().pose()).isEqualTo(BodyPose.SIDE);
            assertThat(result.figures().poseConfidence()).isEqualTo(1.0);
            assertThat(result.advice())
                    .extracting(BodyPhotoProcessor.Advice::code)
                    .containsExactly("POSE");
            assertThat(result.advice().getFirst().text()).contains("saved as side");
            BufferedImage side = SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.085);
            assertThat(processor
                            .process(SyntheticBody.pixels(side), 1200, 1600, BodyPose.SIDE, 1750.0)
                            .advice())
                    .isEmpty();
        } finally {
            FakeLandmarker.turn = 1;
        }
    }

    @Test
    void aHalfTurnedBodyIsMeasuredWithAWiderPlusMinus() {
        BodyFigures square =
                process(SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.085)).figures();
        FakeLandmarker.turn = 0.4;
        try {
            BodyPhotoProcessor.Result turned = process(SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.085));

            assertThat(turned.figures().pose()).isEqualTo(BodyPose.FRONT);
            assertThat(turned.figures().poseConfidence()).isLessThan(PhotoChecks.CLEAR);
            BodyFigures.Level hips = turned.figures().levels().get("hips");
            assertThat(hips.ratio()).isNotNull();
            // At least the pose's share of the figure, which a square-on photo doesn't have.
            assertThat(hips.plusMinus())
                    .isGreaterThan(hips.ratio() * BodyPhotoProcessor.POSE_SPREAD * (1 - PhotoChecks.CLEAR))
                    .isGreaterThan(square.levels().get("hips").plusMinus());
            assertThat(turned.advice())
                    .extracting(BodyPhotoProcessor.Advice::code)
                    .containsExactly("POSE");
        } finally {
            FakeLandmarker.turn = 1;
        }
    }

    @Test
    void aFrontPhotoChosenAsSideIsSavedAsFront() {
        BufferedImage front = SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.085);

        assertThat(processor
                        .process(SyntheticBody.pixels(front), 1200, 1600, BodyPose.SIDE, 1750.0)
                        .figures()
                        .pose())
                .isEqualTo(BodyPose.FRONT);
    }

    @Test
    void twoPeopleAreRefused() {
        BufferedImage one = SyntheticBody.draw(900, 1600, 450, 150, 1300, 0.085);
        BufferedImage two = new BufferedImage(1800, 1600, BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = two.createGraphics();
        g.drawImage(one, 0, 0, null);
        g.drawImage(one, 900, 0, null);
        g.dispose();

        assertThatThrownBy(() -> process(two))
                .isInstanceOfSatisfying(
                        BodyPhotoProcessor.Unusable.class,
                        e -> assertThat(e.reason()).isEqualTo("MORE_THAN_ONE_PERSON"));
    }

    @Test
    void aBlurredPhotoIsRefusedAndASlightlySoftOneIsNot() {
        BufferedImage sharp = SyntheticBody.draw(1200, 1600, 600, 150, 1300, 0.085);

        assertThat(process(blur(sharp, 2)).figures().levels().get("waist").ratio())
                .isCloseTo(0.17, within(0.006));
        assertThatThrownBy(() -> process(blur(sharp, 14)))
                .isInstanceOfSatisfying(
                        BodyPhotoProcessor.Unusable.class,
                        e -> assertThat(e.reason()).isEqualTo("BLURRED"));
    }

    @Test
    void aBodyInTheDarkIsRefused() {
        int w = 100;
        int h = 100;
        float[] grey = new float[w * h];
        Arrays.fill(grey, 0.02f);
        BodyPhotoProcessor.Outline all = (x, y) -> 1;

        assertThatThrownBy(() -> PhotoChecks.checkLight(grey, w, h, all, new double[] {0, 0, w, h}))
                .isInstanceOfSatisfying(
                        BodyPhotoProcessor.Unusable.class,
                        e -> assertThat(e.reason()).isEqualTo("TOO_DARK"));
        Arrays.fill(grey, 0.3f);
        PhotoChecks.checkLight(grey, w, h, all, new double[] {0, 0, w, h});
    }

    /** A Gaussian blur of about σ pixels, as three box blurs each way. */
    private static BufferedImage blur(BufferedImage image, int sigma) {
        int radius = (int) Math.round(Math.sqrt(12.0 * sigma * sigma / 3 + 1) / 2);
        BufferedImage out = image;
        for (int pass = 0; pass < 3; pass++) {
            float[] kernel = new float[2 * radius + 1];
            Arrays.fill(kernel, 1f / kernel.length);
            BufferedImage padded = new BufferedImage(out.getWidth(), out.getHeight(), BufferedImage.TYPE_INT_RGB);
            new java.awt.image.ConvolveOp(
                            new java.awt.image.Kernel(kernel.length, 1, kernel),
                            java.awt.image.ConvolveOp.EDGE_NO_OP,
                            null)
                    .filter(out, padded);
            BufferedImage next = new BufferedImage(out.getWidth(), out.getHeight(), BufferedImage.TYPE_INT_RGB);
            new java.awt.image.ConvolveOp(
                            new java.awt.image.Kernel(1, kernel.length, kernel),
                            java.awt.image.ConvolveOp.EDGE_NO_OP,
                            null)
                    .filter(padded, next);
            out = next;
        }
        return out;
    }
}
