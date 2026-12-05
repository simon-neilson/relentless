package app.relentless.common.web;

import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Shorthand for domain errors rendered as RFC 9457 problem details. Details never echo user data. */
public final class Problems {

    private Problems() {}

    public static ErrorResponseException of(HttpStatus status, String detail) {
        return new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(status, detail), null);
    }

    public static ErrorResponseException notFound(String detail) {
        return of(HttpStatus.NOT_FOUND, detail);
    }

    public static ErrorResponseException badRequest(String detail) {
        return of(HttpStatus.BAD_REQUEST, detail);
    }

    public static ErrorResponseException conflict(String detail) {
        return of(HttpStatus.CONFLICT, detail);
    }

    /**
     * The reason on a 409 when a change was made against a version that has moved on (FR-SYNC-05):
     * another device changed the record first.
     */
    public static final String CHANGED_ELSEWHERE = "CHANGED_ELSEWHERE";

    /** Refuses a change made against {@code expected} when the record is now at {@code actual}. */
    public static void requireVersion(long actual, @Nullable Long expected) {
        if (expected != null && expected != actual) {
            throw conflict("Changed on another device, so this change wasn't saved.", CHANGED_ELSEWHERE);
        }
    }

    /** A conflict with a {@code reason} code, so a client can tell it from others without reading the words. */
    public static ErrorResponseException conflict(String detail, String reason) {
        ErrorResponseException e = conflict(detail);
        e.getBody().setProperty("reason", reason);
        return e;
    }
}
