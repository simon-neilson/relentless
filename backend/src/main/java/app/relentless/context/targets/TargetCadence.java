package app.relentless.context.targets;

/** What period a target's value is for. */
public enum TargetCadence {
    /** Every day, such as protein. */
    DAILY,
    /** Every week, such as training sessions. */
    WEEKLY,
    /**
     * Every month, from the day the person's money month starts (FR-MON-10, the 1st by default), such
     * as a spending limit.
     */
    MONTHLY,
    /** A figure to reach by the target's last day, such as a goal weight. */
    BY_DATE,
    /** A level to hold, with no period, such as resting heart rate. */
    ONGOING
}
