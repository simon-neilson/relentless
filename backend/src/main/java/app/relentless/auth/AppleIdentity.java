package app.relentless.auth;

/**
 * Who a verified Apple ID token says the user is.
 *
 * @param subject the Apple account's stable id ({@code sub}); the account is found by this, never
 *     by email
 * @param audience what the token was issued for (the app's bundle ID), which Apple's token endpoint
 *     needs as the client ID
 * @param email the account's email, if the token has one: real, or a private relay address
 * @param emailVerified whether Apple has verified {@code email}
 * @param privateRelay whether {@code email} is one of Apple's private relay addresses, which never
 *     link to an existing account
 */
public record AppleIdentity(
        String subject, String audience, String email, boolean emailVerified, boolean privateRelay) {

    static final String RELAY_DOMAIN = "@privaterelay.appleid.com";

    @Override
    public String toString() {
        return "AppleIdentity[subject=***, email=***, emailVerified=" + emailVerified + ", privateRelay=" + privateRelay
                + "]";
    }
}
