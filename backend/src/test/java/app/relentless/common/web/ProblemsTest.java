package app.relentless.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.ai.AgentLoop;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponseException;

/** A conflict can carry a reason code, which the app reads instead of the words. */
class ProblemsTest {

    @Test
    void aConflictWithAReasonCarriesIt() {
        ErrorResponseException e = Problems.conflict("Still working on your last message.", AgentLoop.TURN_RUNNING);

        assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(e.getBody().getDetail()).isEqualTo("Still working on your last message.");
        assertThat(e.getBody().getProperties()).containsEntry("reason", "TURN_RUNNING");
    }

    @Test
    void aPlainConflictHasNoReason() {
        var properties =
                Problems.conflict("Answer the question first.").getBody().getProperties();
        assertThat(properties == null || !properties.containsKey("reason")).isTrue();
    }
}
