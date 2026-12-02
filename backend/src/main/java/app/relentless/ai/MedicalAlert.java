package app.relentless.ai;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A prompt to seek medical care (FR-COACH-08), shown above the coaching text, and in the Log chat
 * under what was typed there when it mentions a warning sign (FR-COACH-09).
 *
 * @param signs what was noticed, in plain words
 * @param advice what to do, in a sentence or two
 * @param careLine the standard line for the level, such as when to call emergency services
 */
public record MedicalAlert(Level level, String signs, String advice, String careLine) {

    /** A schema of its own, so the app's client has one name for it wherever an alert appears. */
    @Schema(name = "MedicalAlertLevel", enumAsRef = true)
    public enum Level {
        /** Seek care now. */
        URGENT,
        /** See a doctor soon. */
        SEE_DOCTOR
    }
}
