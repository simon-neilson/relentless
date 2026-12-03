package app.relentless.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Sign in with Microsoft isn't configured (MICROSOFT_CLIENT_ID). */
class MicrosoftSignInUnavailableException extends ErrorResponseException {

    MicrosoftSignInUnavailableException() {
        super(
                HttpStatus.SERVICE_UNAVAILABLE,
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.SERVICE_UNAVAILABLE, "Sign in with Microsoft isn't set up on this server yet."),
                null);
    }
}
