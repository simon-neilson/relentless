package app.relentless.context.targets;

/** How a figure is held against a target's value. */
public enum TargetComparator {
    AT_LEAST,
    AT_MOST,
    EQUAL,
    /** From {@code value} to {@code valueHigh}, both included. */
    BETWEEN
}
