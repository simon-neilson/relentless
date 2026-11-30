package app.relentless.bodyphoto;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** The real model loads, and answers in the shape the processor expects. */
class OnnxPoseLandmarkerTest {

    @Test
    void theModelRunsAndAnswersInTheExpectedShape() {
        Path model = Path.of(new BodyPhotoProperties(null).model());
        assertThat(model).exists();
        try (PoseLandmarker landmarker = new OnnxPoseLandmarker(model.toString())) {
            PoseLandmarker.Detection d = landmarker.detect(new float[PoseLandmarker.SIZE * PoseLandmarker.SIZE * 3]);

            assertThat(d.x()).hasSize(PoseLandmarker.LANDMARKS);
            assertThat(d.mask()).hasSize(PoseLandmarker.SIZE * PoseLandmarker.SIZE);
            // A black square has no body in it.
            assertThat(d.presence()).isLessThan(0.5f);
        } catch (ai.onnxruntime.OrtException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void theModelFileIsTheOneDocumented() throws Exception {
        byte[] bytes = Files.readAllBytes(Path.of(new BodyPhotoProperties(null).model()));
        String sha = java.util.HexFormat.of()
                .formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        assertThat(sha).isEqualTo("9b621e51aaf7bc688176a668938bde67622107157a5c8e564f0a38c8615e845b");
    }
}
