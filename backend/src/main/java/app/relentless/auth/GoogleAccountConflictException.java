package app.relentless.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** The Google account, or the account it would join, is already linked elsewhere. */
class GoogleAccountConflictException extends ErrorResponseException {

    static final String GOOGLE_ACCOUNT_TAKEN = "This Google account is already linked to another Relentless account.";
    static final String ACCOUNT_LINKED_ELSEWHERE =
            "This Relentless account is already linked to a different Google account.";

    GoogleAccountConflictException(String detail) {
        super(HttpStatus.CONFLICT, ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, detail), null);
    }
}
