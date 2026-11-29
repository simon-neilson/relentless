package app.relentless.auth;

/**
 * Tokens for a signed-in session. Send the access token as {@code Authorization: Bearer ...}; when
 * it expires, swap the refresh token for a new pair. Each refresh token works once.
 *
 * @param expiresIn access-token lifetime in seconds
 * @param refreshTokenExpiresIn refresh-token lifetime in seconds
 */
public record TokenResponse(
        String accessToken, String tokenType, long expiresIn, String refreshToken, long refreshTokenExpiresIn) {

    @Override
    public String toString() {
        return "TokenResponse[accessToken=***, refreshToken=***, expiresIn=" + expiresIn + "]";
    }
}
