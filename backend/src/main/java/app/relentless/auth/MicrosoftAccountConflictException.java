package app.relentless.auth;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** The Microsoft account, or the account it would join, is already linked elsewhere. */
class MicrosoftAccountConflictException extends ErrorResponseException {

    static final String MICROSOFT_ACCOUNT_TAKEN =
            "This Microsoft account is already linked to another Relentless account.";
    static final String ACCOUNT_LINKED_ELSEWHERE =
            "This Relentless account is already linked to a different Microsoft account.";

    MicrosoftAccountConflictException(String detail) {
        super(HttpStatus.CONFLICT, ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, detail), null);
    }
}
