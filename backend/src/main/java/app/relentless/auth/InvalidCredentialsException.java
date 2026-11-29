package app.relentless.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Wrong email or password. The response never says which. */
class InvalidCredentialsException extends ErrorResponseException {

    InvalidCredentialsException() {
        super(
                HttpStatus.UNAUTHORIZED,
                ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "The email or password is incorrect."),
                null);
    }
}
