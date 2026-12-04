package app.relentless.consent;

/**
 * The consents (SPEC §9.4): the four asked for on first run (FR-ACC-03), and feature consents asked
 * for when a feature is first used.
 */
public enum ConsentKind {
    /** Acceptance of the terms. */
    TERMS(false),
    /** Acknowledgement of the privacy notice. */
    PRIVACY(false),
    /** Explicit consent to store health information. */
    HEALTH_DATA(true),
    /** Explicit consent to send it to Anthropic for AI processing, outside Australia. */
    AI_PROCESSING(true),
    /**
     * Explicit consent to body progress photos (FR-PHOTO-01): the original processed in memory on the
     * server and discarded, the processed image kept. Asked before the first one, not at onboarding,
     * and handled by the body photos API, because withdrawing it erases them.
     */
    BODY_PHOTOS(true, false),
    /**
     * Explicit consent to send what the AI tasks need to the provider of the person's own AI, under
     * their own account and terms (SPEC FR-OWN-08). Asked when they connect, again when the provider
     * changes, and withdrawn when they disconnect, by the own AI API.
     */
    OWN_AI(true, false),
    /**
     * Consent to let one manager see the areas the person chose (SPEC FR-SHR-03, §9.4). One per
     * manager, recorded again when what's shared changes; stopping sharing withdraws it. Handled by
     * the sharing API.
     */
    SHARE(true, false),
    /** A manager's acceptance of the Manager terms, before their first code (SPEC FR-SHR-11). */
    MANAGER_TERMS(false, false);

    private final boolean withdrawable;
    private final boolean onboarding;

    ConsentKind(boolean withdrawable) {
        this(withdrawable, true);
    }

    ConsentKind(boolean withdrawable, boolean onboarding) {
        this.withdrawable = withdrawable;
        this.onboarding = onboarding;
    }

    /** Asked for on first run, and needed for the app to go on (FR-ACC-03). */
    public boolean isOnboarding() {
        return onboarding;
    }

    /** Terms and privacy can't be withdrawn on their own; deleting the account ends them. */
    public boolean isWithdrawable() {
        return withdrawable;
    }
}
