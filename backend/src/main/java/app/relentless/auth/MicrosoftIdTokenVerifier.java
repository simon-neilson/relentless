package app.relentless.auth;

/** Checks a Microsoft ID token that came back from Microsoft's sign-in (D58). */
public interface MicrosoftIdTokenVerifier {

    /**
     * @param nonce the nonce sent with the sign-in; the token must carry it
     * @throws InvalidMicrosoftTokenException if the token isn't a valid, current Microsoft ID token
     *     for this app and this nonce
     */
    MicrosoftIdentity verify(String idToken, String nonce);
}
