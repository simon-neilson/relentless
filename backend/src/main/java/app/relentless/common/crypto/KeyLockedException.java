package app.relentless.common.crypto;

import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * The account is in Private custody and the request carries no copy of its key that works (SPEC
 * FR-KEY-04): the app or the web asks the person to unlock, and tries again.
 */
public class KeyLockedException extends ErrorResponseException {

    /** The problem's type, so clients can tell this 423 from any other. */
    public static final URI TYPE = URI.create("https://relentless.app/problems/key-locked");

    public KeyLockedException() {
        super(HttpStatus.LOCKED, problem(), null);
    }

    private static ProblemDetail problem() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.LOCKED, "Your data is locked with your own key. Unlock it on this device to continue.");
        problem.setType(TYPE);
        problem.setTitle("Locked");
        return problem;
    }
}
