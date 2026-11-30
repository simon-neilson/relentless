package app.relentless.bodyphoto;

/** Which way the body faces the camera in a body photo (FR-PHOTO-02). */
public enum BodyPose {
    FRONT,
    SIDE,
    BACK;

    /** Front and back photos compare widths; side photos compare depths. */
    boolean facing() {
        return this != SIDE;
    }
}
