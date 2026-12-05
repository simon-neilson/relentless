package app.relentless.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Sign in with Apple isn't configured (APPLE_TEAM_ID, APPLE_SIWA_KEY_ID, APPLE_SIWA_KEY). */
class AppleSignInUnavailableException extends ErrorResponseException {

    AppleSignInUnavailableException() {
        super(
                HttpStatus.SERVICE_UNAVAILABLE,
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.SERVICE_UNAVAILABLE, "Sign in with Apple isn't set up on this server yet."),
                null);
    }
}
