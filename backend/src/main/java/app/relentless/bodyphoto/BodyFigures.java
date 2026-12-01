package app.relentless.bodyphoto;

import java.util.Map;

/**
 * What processing measured on one body photo (FR-PHOTO-06), stored encrypted with the processed
 * image. No pixels of the original.
 *
 * @param version the measuring method; raise it when the method changes, since figures measured by
 *     different methods shouldn't be compared without saying so
 * @param pose the pose it was measured as
 * @param heightPx the body's height in the original photo, in pixels, from the soles to the top of
 *     the head; worked out from the torso when {@code heightEstimated}
 * @param levels each level's figure, by name ({@link Level#NAMES})
 * @param frame where the processed image sits in the original frame
 * @param presence how sure the model was that there's one body, 0 to 1
 * @param legs hips-to-ankles over shoulders-to-hips, along the body: it changes with the camera's
 *     height, so two photos taken from different heights show it; null in figures from before it was
 *     kept
 * @param poseConfidence how sure we are of the pose, 0 to 1: a half-turned body is measured anyway,
 *     with a wider ± (FR-PHOTO-03); null in figures from before it was kept, which were refused below
 *     full confidence's threshold
 * @param torsoShare shoulders to hips over the height, from a photo with the whole body in frame: the
 *     person's own ruler for photos with the head or feet out of frame; null otherwise
 * @param heightEstimated the head or feet were out of frame, so {@code heightPx} was worked out from
 *     the torso; null when the whole body was in frame
 */
public record BodyFigures(
        int version,
        BodyPose pose,
        double heightPx,
        Map<String, Level> levels,
        Frame frame,
        double presence,
        @org.jspecify.annotations.Nullable Double legs,
        @org.jspecify.annotations.Nullable Double poseConfidence,
        @org.jspecify.annotations.Nullable Double torsoShare,
        @org.jspecify.annotations.Nullable Boolean heightEstimated) {

    /** The current measuring method. */
    public static final int VERSION = 1;

    /**
     * One width (front or back) or depth (side), as a fraction of the body's height in the same photo.
     *
     * @param ratio null when it couldn't be measured
     * @param plusMinus its uncertainty, in the same units
     * @param excluded why it wasn't measured, such as {@code ARMS_TOUCHING}; null when it was
     */
    public record Level(Double ratio, double plusMinus, String excluded) {

        /** The levels, top to bottom. */
        public static final java.util.List<String> NAMES =
                java.util.List.of("neck", "shoulders", "chest", "upperArm", "waist", "hips", "thigh");

        static Level of(double ratio, double plusMinus) {
            return new Level(ratio, plusMinus, null);
        }

        static Level excluded(String reason) {
            return new Level(null, 0, reason);
        }
    }

    /**
     * Maps the original photo onto the processed image: {@code x' = a·x + b·y + c}, {@code y' = d·x +
     * e·y + f}, in pixels, so the camera can draw the last photo where the body was (FR-PHOTO-02).
     */
    public record Frame(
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
}
