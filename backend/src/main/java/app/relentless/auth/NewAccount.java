package app.relentless.auth;

/**
 * What a sign-in needs to make a new account, if it comes to that.
 *
 * @param inviteCode needed to make an account; without it, an identity with no account gets 403
 * @param timezone the phone's or browser's IANA time zone
 * @param preferredName optional; the name the coach uses
 */
public record NewAccount(String inviteCode, String timezone, String preferredName) {

    @Override
    public String toString() {
        return "NewAccount[inviteCode=***, timezone=" + timezone + "]";
    }
}
