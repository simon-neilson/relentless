package app.relentless.auth;

/**
 * Who a verified Microsoft ID token says the user is (D58).
 *
 * @param subject the account's stable id, its tenant and object ids ({@code tid/oid}); the account
 *     is found by this, never by email
 * @param email the account's email, if the token has one
 * @param emailVerified whether Microsoft vouches that the person owns {@code email}: a personal
 *     Microsoft account, or a work account whose email domain the organisation has proved it owns
 *     ({@code xms_edov}). Otherwise anyone who runs a Microsoft tenant could claim any email
 */
public record MicrosoftIdentity(String subject, String email, boolean emailVerified) {

    @Override
    public String toString() {
        return "MicrosoftIdentity[subject=***, email=***, emailVerified=" + emailVerified + "]";
    }
}
