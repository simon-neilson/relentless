package app.relentless.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Unknown, used or expired invite code. The response doesn't say which. */
class InvalidInviteException extends ErrorResponseException {

    InvalidInviteException() {
        super(
                HttpStatus.BAD_REQUEST,
                ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "The invite code is invalid or has expired."),
                null);
    }
}
