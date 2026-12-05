package app.relentless.settings;

public enum SettingType {
    /** A whole number, optionally within min and max. */
    INTEGER,
    /** Any number, optionally within min and max. */
    DECIMAL,
    BOOLEAN,
    /** One of a fixed list of strings. */
    CHOICE,
    /** A list of numbers, each within min and max, such as the plates you have (FR-TRN-20). */
    NUMBERS,
    /**
     * Steps of a share of a weight and reps, as {@code [{"percent": 50, "reps": 5}]}, each percent
     * within min and max; a percent of 0 is the empty bar. Such as a warm-up ramp (FR-TRN-20).
     */
    STEPS
}
