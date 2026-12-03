package app.relentless.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** A browser sign-in ticket that's malformed, expired, for another client, or without its verifier. */
class InvalidBrowserTicketException extends ErrorResponseException {

    InvalidBrowserTicketException() {
        super(
                HttpStatus.UNAUTHORIZED,
                ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "That sign-in didn't work. Try again."),
                null);
    }
}
