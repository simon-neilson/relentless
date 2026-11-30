package app.relentless.bodyphoto;

import ai.onnxruntime.OrtException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.stereotype.Component;

/** Opens the pose model for one photo (SPEC §4.17). Tests replace it with a stand-in. */
@Component
class PoseModels {

    private final BodyPhotoProperties properties;

    PoseModels(BodyPhotoProperties properties) {
        this.properties = properties;
    }

    /** Close it when done. */
    PoseLandmarker open() {
        Path path = Path.of(properties.model());
        if (!Files.isReadable(path)) {
            throw new IllegalStateException("The pose model isn't at " + path.toAbsolutePath());
        }
        try {
            return new OnnxPoseLandmarker(path.toString());
        } catch (OrtException e) {
            throw new IllegalStateException("Can't load the pose model", e);
        }
    }
}
