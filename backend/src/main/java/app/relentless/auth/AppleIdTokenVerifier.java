package app.relentless.auth;

/** Checks an Apple ID token the app got from Apple's sign-in sheet (FR-IOS-02). */
public interface AppleIdTokenVerifier {

    /**
     * @param rawNonce the nonce the app made; Apple was given its SHA-256, and the token must carry it
     * @throws InvalidAppleTokenException if the token isn't a valid, current Apple ID token for this
     *     app and this nonce
     */
    AppleIdentity verify(String identityToken, String rawNonce);
}
