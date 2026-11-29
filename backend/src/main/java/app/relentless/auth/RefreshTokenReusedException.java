package app.relentless.auth;

/**
 * A refresh token was used after it had already been rotated, which suggests it was copied. The
 * whole session has been revoked; the client sees the same response as for any invalid token.
 */
class RefreshTokenReusedException extends InvalidRefreshTokenException {}
