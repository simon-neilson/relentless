package app.relentless.common.web;

import java.util.UUID;

/**
 * The signed-in user, taken from the verified access token. Declare it as a controller method
 * parameter to receive it.
 *
 * @param id the user's id (the token's subject)
 * @param sessionId the sign-in session (refresh-token family) the token belongs to
 */
public record CurrentUser(UUID id, UUID sessionId) {

    /** The access-token claim that holds the session id. */
    public static final String SESSION_CLAIM = "sid";

    /** The access-token claim that marks a demo account's token (FR-ACC-12). */
    public static final String DEMO_CLAIM = "demo";
}
