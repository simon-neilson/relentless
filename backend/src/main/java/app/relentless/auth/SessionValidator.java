package app.relentless.auth;

import app.relentless.common.web.CurrentUser;
import java.util.UUID;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Rejects access tokens whose session has ended, so signing out, refresh-token reuse and account
 * deletion take effect at once rather than when the access token expires (FR-ACC-02).
 */
@Component
class SessionValidator implements OAuth2TokenValidator<Jwt> {

    private static final OAuth2Error SESSION_ENDED =
            new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, "The session has ended", null);

    private final AuthLookup lookup;

    SessionValidator(AuthLookup lookup) {
        this.lookup = lookup;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt token) {
        String sessionId = token.getClaimAsString(CurrentUser.SESSION_CLAIM);
        if (sessionId == null) {
            return OAuth2TokenValidatorResult.failure(SESSION_ENDED);
        }
        try {
            // The session must still belong to the token's account: a demo account's sessions move to
            // its replacement when its data moves forward (FR-ACC-12), and a token for the old one
            // must be renewed.
            return lookup.sessionUser(UUID.fromString(sessionId))
                            .map(user -> user.toString().equals(token.getSubject()))
                            .orElse(false)
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(SESSION_ENDED);
        } catch (IllegalArgumentException notAUuid) {
            return OAuth2TokenValidatorResult.failure(SESSION_ENDED);
        }
    }
}
