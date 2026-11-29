package app.relentless.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Unknown, expired or revoked refresh token: the client must sign in again. */
class InvalidRefreshTokenException extends ErrorResponseException {

    InvalidRefreshTokenException() {
        super(
                HttpStatus.UNAUTHORIZED,
                ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, "Please sign in again."),
                null);
    }
}
