package app.relentless.auth;

import java.util.Optional;

/**
 * Apple's token endpoints, which Sign in with Apple needs beside the ID token (FR-IOS-02): swapping
 * the authorisation code from the first sign-in for a refresh token, and revoking it when the
 * account is deleted, as Apple requires.
 */
public interface AppleTokens {

    /** Whether the server has the key that talks to Apple. Without it, Apple sign-in is off. */
    boolean available();

    /**
     * @param clientId the bundle ID or Services ID the ID token was issued for
     * @param redirectUri the return URL of Apple's web sign-in, which Apple wants again for a code
     *     that came from it; null for the iPhone's sign-in sheet
     * @return Apple's refresh token, or empty if Apple refused the code or couldn't be reached
     */
    Optional<String> refreshToken(String clientId, String authorizationCode, String redirectUri);

    /**
     * Revokes a refresh token, trying each configured client ID until Apple accepts one (Apple wants
     * the one the token was issued for).
     *
     * @return whether Apple accepted the revocation
     */
    boolean revoke(String refreshToken);
}
