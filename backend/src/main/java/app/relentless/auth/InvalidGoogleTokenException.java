package app.relentless.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** A Google ID token that isn't valid, current, or meant for this app. */
public class InvalidGoogleTokenException extends ErrorResponseException {

    public InvalidGoogleTokenException() {
        super(
                HttpStatus.UNAUTHORIZED,
                ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "The Google sign-in didn't work. Try again."),
                null);
    }
}
