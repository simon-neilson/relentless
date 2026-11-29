package app.relentless.training;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Problem responses for the training API (RFC 9457). Details never echo what was submitted. */
final class TrainingProblems {

    private TrainingProblems() {}

    static ErrorResponseException problem(HttpStatus status, String detail) {
        return new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(status, detail), null);
    }

    static ErrorResponseException notFound(String what) {
        return problem(HttpStatus.NOT_FOUND, "No such " + what);
    }
}
