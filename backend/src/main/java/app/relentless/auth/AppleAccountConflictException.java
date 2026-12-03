package app.relentless.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** The Apple account, or the account it would join, is already linked elsewhere. */
class AppleAccountConflictException extends ErrorResponseException {

    static final String APPLE_ACCOUNT_TAKEN = "This Apple account is already linked to another Relentless account.";
    static final String ACCOUNT_LINKED_ELSEWHERE =
            "This Relentless account is already linked to a different Apple account.";

    AppleAccountConflictException(String detail) {
        super(HttpStatus.CONFLICT, ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, detail), null);
    }
}
