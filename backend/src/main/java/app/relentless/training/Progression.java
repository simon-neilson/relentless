package app.relentless.training;

import java.math.BigDecimal;

/**
 * A method for suggesting the next set's weight (FR-TRN-09, SPEC §5.6). Chosen by the
 * {@code training.progression} setting; new methods are added as further strategies (FR-ENG-05).
 * Suggestions work on the entered load, not the counted one.
 */
interface Progression {

    /** The setting value that selects this method. */
    String key();

    Suggestion suggest(Input input);

    /** A set as done: entered load and reps. */
    record Done(BigDecimal load, int reps) {}

    /**
     * @param last the same set in the last occurrence of the exercise, or null
     * @param earlierToday the previous working set today, or null
     * @param earlierTodaySuggested what was suggested for that set, or null
     * @param lowerIsHarder true for bodyweight-minus-assist, where less assist means more load
     */
    record Input(
            Done last,
            Done earlierToday,
            Suggestion earlierTodaySuggested,
            BigDecimal step,
            int repMin,
            int repMax,
            BigDecimal startLoad,
            boolean lowerIsHarder,
            int dropRepsThreshold,
            int fatigueRepDrop) {}

    /**
     * @param basis why: {@code LAST_TIME}, {@code EARLIER_TODAY}, {@code START_LOAD} or {@code NONE}
     *     when there is nothing to go on (load and reps are then null)
     */
    record Suggestion(BigDecimal load, Integer reps, String basis) {

        static final Suggestion NONE = new Suggestion(null, null, "NONE");
    }
}
