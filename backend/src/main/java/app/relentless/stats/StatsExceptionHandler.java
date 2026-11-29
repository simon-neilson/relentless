package app.relentless.stats;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** A window, metric or aggregation the service can't read is the caller's mistake: a 400 that says why. */
@RestControllerAdvice(basePackageClasses = StatsExceptionHandler.class)
class StatsExceptionHandler {

    @ExceptionHandler(InvalidWindowException.class)
    ProblemDetail invalid(InvalidWindowException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }
}
