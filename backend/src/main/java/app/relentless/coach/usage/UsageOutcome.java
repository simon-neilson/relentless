package app.relentless.coach.usage;

/** How a call to Claude ended, for the usage screen. */
public enum UsageOutcome {
    /** An answer came back. */
    OK,
    /** Claude declined, even after the refusal fallback (SPEC §6.6). */
    REFUSED,
    /** The call failed or timed out after using tokens. */
    FAILED
}
