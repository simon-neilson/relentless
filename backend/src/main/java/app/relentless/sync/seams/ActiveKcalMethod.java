package app.relentless.sync.seams;

/**
 * How a device active-calorie figure was worked out (FR-DEV-06). Samsung Health shares total
 * calories but not active calories, so most come from total minus basal.
 */
public enum ActiveKcalMethod {
    /** From active-calorie records, where an app shares them. */
    RECORDS,
    /** Total calories minus the basal metabolic rate record in force that day. */
    TOTAL_MINUS_BMR_RECORD,
    /** Total calories minus the engine's Estimated BMR, when there is no BMR record. */
    TOTAL_MINUS_ESTIMATED_BMR,
    /** Not enough to work it out. */
    UNKNOWN
}
