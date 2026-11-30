package app.relentless.auth;

/**
 * Who a verified Google ID token says the user is.
 *
 * @param subject the Google account's stable id ({@code sub}); emails can change, this can't
 * @param email the account's email, if the token has one
 * @param emailVerified whether Google has verified that the user owns {@code email}
 */
public record GoogleIdentity(String subject, String email, boolean emailVerified) {

    @Override
    public String toString() {
        return "GoogleIdentity[subject=***, email=***, emailVerified=" + emailVerified + "]";
    }
}
