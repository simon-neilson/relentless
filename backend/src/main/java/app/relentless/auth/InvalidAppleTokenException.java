package app.relentless.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** An Apple ID token that isn't valid, current, or meant for this app and nonce. */
public class InvalidAppleTokenException extends ErrorResponseException {

    public InvalidAppleTokenException() {
        super(
                HttpStatus.UNAUTHORIZED,
                ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "The Apple sign-in didn't work. Try again."),
                null);
    }
}
