package app.relentless.auth;

/** Checks a Google ID token the app got from Credential Manager (FR-ACC-01). */
public interface GoogleIdTokenVerifier {

    /**
     * @throws InvalidGoogleTokenException if the token isn't a valid, current Google ID token for
     *     one of this API's client IDs
     * @throws GoogleSignInUnavailableException if no client ID is configured
     */
    GoogleIdentity verify(String idToken);
}
