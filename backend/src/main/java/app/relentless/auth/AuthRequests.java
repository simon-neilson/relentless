package app.relentless.auth;

import app.relentless.common.validation.TimeZoneId;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** Request bodies for the auth endpoints. Their toString never includes secrets. */
final class AuthRequests {

    private AuthRequests() {}

    /**
     * @param idToken the Google ID token from Credential Manager, issued for the server client ID
     * @param inviteCode needed only to create an account; without one, a Google account with no
     *     Relentless account gets 403
     * @param timezone the phone's IANA time zone, such as {@code Australia/Sydney}, for a new account
     * @param preferredName optional, for a new account; the name the coach uses
     */
    record GoogleSignInRequest(
            @NotBlank @Size(max = 4096) String idToken,
            @Size(max = 64) String inviteCode,
            @NotBlank @TimeZoneId String timezone,
            @Size(min = 1, max = 50) String preferredName) {

        @Override
        public String toString() {
            return "GoogleSignInRequest[idToken=***, inviteCode=***, timezone=" + timezone + "]";
        }
    }

    /** @param idToken a Google ID token for the Google account to link, issued for the server client ID */
    record GoogleLinkRequest(@NotBlank @Size(max = 4096) String idToken) {

        @Override
        public String toString() {
            return "GoogleLinkRequest[idToken=***]";
        }
    }

    /**
     * @param identityToken the Apple ID token from Apple's sign-in sheet
     * @param authorizationCode the authorisation code from the same sheet, swapped once for Apple's
     *     refresh token so it can be revoked when the account is deleted
     * @param nonce the raw nonce the app made; Apple was given its SHA-256
     * @param inviteCode needed only to create an account; without one, an Apple account with no
     *     Relentless account gets 403
     * @param timezone the phone's IANA time zone, for a new account
     * @param preferredName optional, for a new account: Apple gives the name only at the first sign-in
     */
    record AppleSignInRequest(
            @NotBlank @Size(max = 8192) String identityToken,
            @Size(max = 1024) String authorizationCode,
            @NotBlank @Size(max = 256) String nonce,
            @Size(max = 64) String inviteCode,
            @NotBlank @TimeZoneId String timezone,
            @Size(min = 1, max = 50) String preferredName) {

        @Override
        public String toString() {
            return "AppleSignInRequest[identityToken=***, authorizationCode=***, nonce=***, inviteCode=***, timezone="
                    + timezone + "]";
        }
    }

    /** A fresh Apple sign-in, for the Apple account to link. */
    record AppleLinkRequest(
            @NotBlank @Size(max = 8192) String identityToken,
            @Size(max = 1024) String authorizationCode,
            @NotBlank @Size(max = 256) String nonce) {

        @Override
        public String toString() {
            return "AppleLinkRequest[identityToken=***, authorizationCode=***, nonce=***]";
        }
    }

    /** Only for accounts made before Google sign-in that aren't linked yet. */
    record LoginRequest(
            @NotBlank @Size(max = 254) String email,
            @NotBlank @Size(max = 128) String password) {

        @Override
        public String toString() {
            return "LoginRequest[email=***, password=***]";
        }
    }

    /**
     * Signs in to a demo account (FR-ACC-12).
     *
     * @param profileId the demo profile chosen
     * @param timezone the phone's or browser's IANA time zone; a demo opened for the first time is
     *     built in it
     */
    record DemoSignInRequest(
            @NotNull UUID profileId, @NotBlank @TimeZoneId String timezone) {}

    /** @param sharedComputer end the session's cookie when the browser closes */
    record WebDemoSignInRequest(
            @NotNull UUID profileId, @NotBlank @TimeZoneId String timezone, boolean sharedComputer) {}

    /**
     * A demo profile to choose (FR-ACC-12): a made-up person whose shared account anyone can open.
     *
     * @param name such as "Ava, 38"
     * @param summary who they are and what their account shows
     */
    record DemoProfileOption(UUID id, String name, String summary) {}

    /** @param enabled false when this server offers no demo accounts */
    record DemoProfilesResponse(boolean enabled, List<DemoProfileOption> profiles) {}

    /** Used to refresh and to sign out. */
    record RefreshTokenRequest(@NotBlank @Size(max = 128) String refreshToken) {

        @Override
        public String toString() {
            return "RefreshTokenRequest[refreshToken=***]";
        }
    }
}
