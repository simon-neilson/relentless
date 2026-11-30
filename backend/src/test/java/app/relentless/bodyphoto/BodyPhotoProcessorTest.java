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
    void refusesABodyWithItsFeetOutOfFrame() {
        BufferedImage cut = SyntheticBody.draw(1200, 1300, 600, 150, 1300, 0.085);

        assertThatThrownBy(() -> process(cut))
                .isInstanceOfSatisfying(
                        BodyPhotoProcessor.Unusable.class,
                        e -> assertThat(e.reason()).isEqualTo("NOT_WHOLE_BODY"));
    }

    @Test
    void refusesABodyTooFarAway() {
        BufferedImage small = SyntheticBody.draw(1200, 1600, 600, 600, 500, 0.085);

        assertThatThrownBy(() -> process(small))
                .isInstanceOfSatisfying(
                        BodyPhotoProcessor.Unusable.class,
                        e -> assertThat(e.reason()).isEqualTo("TOO_FAR"));
    }

    private static int alpha(BufferedImage image, int x, int y) {
        return image.getRaster().getSample(x, y, 1);
    }
}
