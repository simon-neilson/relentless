package app.relentless.consent;

/** The four first-run consents (FR-ACC-03, SPEC §9.4). */
public enum ConsentKind {
    /** Acceptance of the terms. */
    TERMS(false),
    /** Acknowledgement of the privacy notice. */
    PRIVACY(false),
    /** Explicit consent to store health information. */
    HEALTH_DATA(true),
    /** Explicit consent to send it to Anthropic for AI processing, outside Australia. */
    AI_PROCESSING(true);

    private final boolean withdrawable;

    ConsentKind(boolean withdrawable) {
        this.withdrawable = withdrawable;
    }

    /** Terms and privacy can't be withdrawn on their own; deleting the account ends them. */
    public boolean isWithdrawable() {
        return withdrawable;
    }
}
