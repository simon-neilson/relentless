package app.relentless.bodyphoto;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Body photo settings ({@code relentless.body-photos}).
 *
 * @param model the pose landmark model's file (backend/models/pose_landmarks_heavy.onnx, copied to
 *     /app/models in the image)
 */
@ConfigurationProperties("relentless.body-photos")
public record BodyPhotoProperties(String model) {

    public BodyPhotoProperties {
        if (model == null || model.isBlank()) {
            model = "models/pose_landmarks_heavy.onnx";
        }
    }
}
