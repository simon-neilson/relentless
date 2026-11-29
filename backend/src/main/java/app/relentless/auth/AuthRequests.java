package app.relentless.auth;

import app.relentless.common.validation.TimeZoneId;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request bodies for the auth endpoints. Their toString never includes secrets. */
final class AuthRequests {

    private AuthRequests() {}

    /**
     * @param timezone the phone's IANA time zone, such as {@code Australia/Sydney}
     * @param preferredName optional; the name the coach uses
     */
    record RegisterRequest(
            @NotBlank @Size(max = 64) String inviteCode,
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 12, max = 128) String password,
            @NotBlank @TimeZoneId String timezone,
            @Size(min = 1, max = 50) String preferredName) {

        @Override
        public String toString() {
            return "RegisterRequest[inviteCode=***, email=***, password=***, timezone=" + timezone + "]";
        }
    }

    record LoginRequest(
            @NotBlank @Size(max = 254) String email,
            @NotBlank @Size(max = 128) String password) {

        @Override
        public String toString() {
            return "LoginRequest[email=***, password=***]";
        }
    }

    /** Used to refresh and to sign out. */
    record RefreshTokenRequest(@NotBlank @Size(max = 128) String refreshToken) {

        @Override
        public String toString() {
            return "RefreshTokenRequest[refreshToken=***]";
        }
    }
}
