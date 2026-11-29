package app.relentless.settings;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

class InvalidSettingsException extends ErrorResponseException {

    InvalidSettingsException(List<Map<String, String>> errors) {
        super(
                HttpStatus.BAD_REQUEST,
                ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Some settings are invalid."),
                null);
        getBody().setProperty("errors", errors);
    }
}
