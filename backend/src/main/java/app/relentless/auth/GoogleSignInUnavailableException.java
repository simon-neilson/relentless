package app.relentless.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** No Google OAuth client ID is configured (GOOGLE_OAUTH_CLIENT_ID). */
class GoogleSignInUnavailableException extends ErrorResponseException {

    GoogleSignInUnavailableException() {
        super(
                HttpStatus.SERVICE_UNAVAILABLE,
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.SERVICE_UNAVAILABLE, "Google sign-in isn't set up on this server yet."),
                null);
    }
}
