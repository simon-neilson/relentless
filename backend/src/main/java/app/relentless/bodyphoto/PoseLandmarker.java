package app.relentless.bodyphoto;

/**
 * Finds a body's landmarks and outline in a 256 × 256 crop (SPEC §4.17, FR-PHOTO-03). Behind an
 * interface so tests can stand in for the model.
 */
interface PoseLandmarker extends AutoCloseable {

    /** The crop's side, in pixels. */
    int SIZE = 256;

    /** How many landmarks there are: the 33 of MediaPipe's pose topology, then 6 auxiliary ones. */
    int LANDMARKS = 39;

    /**
     * @param rgb the crop as {@link #SIZE}² pixels in rows, red, green then blue, each 0 to 1
     */
    Detection detect(float[] rgb);

    /** Frees the model's memory. */
    @Override
    default void close() {}

    /**
     * What the model found, in the crop's pixels.
     *
     * @param x each landmark's x
     * @param y each landmark's y
     * @param visibility each landmark's visibility, as a logit
     * @param presence how sure it is there's a body at all, as a logit
     * @param mask {@link #SIZE}² logits in rows: how sure each pixel is the body
     */
    record Detection(float[] x, float[] y, float[] visibility, float presence, float[] mask) {}
}
