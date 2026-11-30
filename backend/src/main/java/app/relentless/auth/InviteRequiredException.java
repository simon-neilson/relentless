package app.relentless.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** A Google sign-in for a new account, without an invite code. The app answers by asking for one. */
class InviteRequiredException extends ErrorResponseException {

    InviteRequiredException() {
        super(
                HttpStatus.FORBIDDEN,
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.FORBIDDEN,
                        "No account uses this Google account yet. Creating one needs an invite code."),
                null);
    }
}
