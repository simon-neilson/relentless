package app.relentless.bodyphoto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Request and response bodies for {@code /api/v1/body-photos} (SPEC §4.17). */
public final class BodyPhotosApi {

    private BodyPhotosApi() {}

    /**
     * @param current agreed to, not withdrawn, at the current version (FR-PHOTO-01)
     * @param grantedVersion the version last agreed to, if any
     */
    public record BodyPhotoConsentView(
            boolean current,
            int currentVersion,
            @Schema(nullable = true) Integer grantedVersion) {}

    /** @param version the version of the consent text shown */
    public record BodyPhotoConsentRequest(@NotNull @Positive Integer version) {}

    /**
     * One level's figure (FR-PHOTO-06): a width (front, back) or depth (side) as a fraction of the
     * body's height in the same photo.
     *
     * @param level neck, shoulders, chest, upperArm, waist, hips or thigh
     * @param ratio null when it wasn't measured
     * @param excluded why not, such as ARMS_TOUCHING
     */
    public record BodyPhotoLevel(
            String level,
            @Schema(nullable = true) Double ratio,
            double plusMinus,
            @Schema(nullable = true) String excluded) {}

    /**
     * The change in one level between two photos of the same pose.
     *
     * @param percent later against earlier
     * @param plusMinus the combined uncertainty, in percentage points
     * @param real bigger than its uncertainty
     */
    public record BodyPhotoChange(String level, double percent, double plusMinus, boolean real) {}

    /**
     * A circumference estimated from a front (or back) and a side photo on the same day.
     *
     * @param site waist, hip, chest, thigh or neck: the measurement type it matches
     * @param calibrated scaled by your tape measurements (FR-PHOTO-06); otherwise from your profile height
     * @param calibrationPairs how many tape-and-photo pairs the scale comes from
     */
    public record BodyPhotoCircumference(
            String site, double cm, double plusMinus, boolean calibrated, int calibrationPairs) {}

    /** Maps the original photo onto the processed image (FR-PHOTO-05): x' = a·x + b·y + c, y' = d·x + e·y + f. */
    public record BodyPhotoFrame(
            int sourceWidth,
            int sourceHeight,
            int width,
            int height,
            double a,
            double b,
            double c,
            double d,
            double e,
            double f) {}

    /**
     * A body photo as the Log shows it.
     *
     * @param purged the image was erased for good; only its details are left
     * @param comparedWith the photo of the same pose before this one, which {@code changes} are against
     * @param circumferences estimates for this photo's day, when it has a front (or back) and a side photo
     */
    public record BodyPhotoView(
            UUID id,
            LocalDate occurredOn,
            @Schema(nullable = true) LocalTime time,
            BodyPose pose,
            @Schema(nullable = true) String note,
            boolean deleted,
            boolean purged,
            Instant createdAt,
            List<BodyPhotoLevel> levels,
            @Schema(nullable = true) BodyPhotoFrame frame,
            @Schema(nullable = true) UUID comparedWith,
            List<BodyPhotoChange> changes,
            List<BodyPhotoCircumference> circumferences) {}

    public record BodyPhotosResponse(List<BodyPhotoView> photos) {}

    /**
     * Something that makes a photo harder to compare, found before it's saved. Advice, not a refusal:
     * the photo can still be saved.
     *
     * @param code CAMERA_HEIGHT, POSE or PARTLY_IN_FRAME (from the measurements), or from Claude's
     *     check: LOOSE_CLOTHING, STANCE, WRONG_POSE, CAMERA_ANGLE, LIGHTING or OTHER
     * @param advice one sentence on what to do differently when retaking it
     */
    public record BodyPhotoProblem(String code, String advice) {}

    /**
     * A processed photo, not saved yet (FR-PHOTO-03). Save it with its token within 15 minutes, or it's
     * forgotten.
     *
     * @param image the processed image, a PNG of grey and alpha, Base64
     * @param checked Claude looked at the processed image; false when the check is off or failed
     * @param problems what may make it harder to compare; empty when nothing was found
     */
    public record BodyPhotoPreview(
            UUID token,
            BodyPose pose,
            String image,
            List<BodyPhotoLevel> levels,
            BodyPhotoFrame frame,
            @Schema(nullable = true) UUID comparedWith,
            List<BodyPhotoChange> changes,
            boolean checked,
            List<BodyPhotoProblem> problems) {}

    /**
     * A photo added from the gallery and saved in one step, its pose found from the body
     * (FR-PHOTO-11).
     *
     * @param checked Claude looked at the processed image; false when the check is off or failed, or
     *     this is a retry of a photo already added
     * @param problems advice on what may make it harder to compare; it's saved regardless
     */
    public record BodyPhotoAdded(
            UUID changesetId, BodyPhotoView photo, boolean checked, List<BodyPhotoProblem> problems, int undoSeconds) {}

    /** @param occurredOn the day it's for; today when left out */
    public record BodyPhotoSaveRequest(
            @NotNull UUID token,
            @Schema(nullable = true) LocalDate occurredOn,
            @Schema(nullable = true) LocalTime time,
            @Schema(nullable = true) BodyPose pose,
            @Schema(nullable = true) @Size(max = 500) String note) {}

    /**
     * Only the fields given change.
     *
     * @param clearTime removes the time
     * @param note an empty note removes it
     */
    public record BodyPhotoPatch(
            @Schema(nullable = true) LocalDate occurredOn,
            @Schema(nullable = true) LocalTime time,
            @Schema(nullable = true) Boolean clearTime,
            @Schema(nullable = true) BodyPose pose,
            @Schema(nullable = true) @Size(max = 500) String note) {}

    /** @param changesetId undo it with {@code POST /changesets/{id}/undo}; null when nothing changed */
    public record BodyPhotoChangeResult(
            @Schema(nullable = true) UUID changesetId, BodyPhotoView photo, int undoSeconds) {}

    /** Two photos of the same pose and the change between them. */
    public record BodyPhotoComparison(BodyPhotoView earlier, BodyPhotoView later, List<BodyPhotoChange> changes) {}
}
