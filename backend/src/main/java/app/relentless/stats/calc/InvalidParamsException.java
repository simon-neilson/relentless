package app.relentless.stats.calc;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Engine settings that aren't allowed: a 400 that names each one, as settings errors do. */
class InvalidParamsException extends ErrorResponseException {

    InvalidParamsException(List<Map<String, String>> errors) {
        super(
                HttpStatus.BAD_REQUEST,
                ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Some engine settings are invalid."),
                null);
        getBody().setProperty("errors", errors);
    }
}
