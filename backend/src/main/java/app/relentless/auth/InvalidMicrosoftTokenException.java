package app.relentless.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** A Microsoft ID token that isn't valid, current, or meant for this app and nonce. */
public class InvalidMicrosoftTokenException extends ErrorResponseException {

    public InvalidMicrosoftTokenException() {
        super(
                HttpStatus.UNAUTHORIZED,
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.UNAUTHORIZED, "The Microsoft sign-in didn't work. Try again."),
                null);
    }
}
