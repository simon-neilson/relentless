package app.relentless.auth;

import java.util.UUID;

/**
 * Codes other than invites that let a new account in: a manager's code (SPEC FR-SHR-02), which
 * also records who joined with it (FR-SHR-10). The sharing feature provides it.
 */
public interface SignupCodes {

    /** Whether the code can let a new account in now. Called before the account exists. */
    boolean canAdmit(String code);

    /**
     * Lets the new account in with the code, in the registration's transaction, bound to the new
     * account. False when the code can no longer let anyone in.
     */
    boolean admit(String code, UUID newUserId);

    /** After an invite is redeemed: a manager invite makes the new account a manager (FR-SHR-01). */
    void afterInvite(UUID newUserId, String preferredName);
}
