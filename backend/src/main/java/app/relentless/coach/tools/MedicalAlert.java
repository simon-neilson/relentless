package app.relentless.coach.tools;

/**
 * A prompt to seek medical care (FR-COACH-08), shown above the coaching text.
 *
 * @param signs what was noticed, in plain words
 * @param advice what to do, in a sentence or two
 * @param careLine the standard line for the level, such as when to call emergency services
 */
public record MedicalAlert(Level level, String signs, String advice, String careLine) {

    public enum Level {
        /** Seek care now. */
        URGENT,
        /** See a doctor soon. */
        SEE_DOCTOR
    }
}
