package app.relentless.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.anthropic.core.JsonValue;
import com.anthropic.core.http.Headers;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.BadRequestException;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A failed Claude call is logged with what's needed to trace it, and not the API's message. */
class AgentLoopDescribeTest {

    @Test
    void anApiErrorGivesItsStatusTypeAndRequestId() {
        BadRequestException e = BadRequestException.builder()
                .headers(Headers.builder().put("request-id", "req_test").build())
                .body(JsonValue.from(Map.of(
                        "type",
                        "error",
                        "error",
                        Map.of("type", "invalid_request_error", "message", "something quoting the request"))))
                .build();

        String described = AgentLoop.describe(e);

        assertThat(described)
                .startsWith("BadRequestException status=400")
                .contains("type=invalid_request_error")
                .contains("request=req_test")
                .doesNotContain("quoting");
    }

    @Test
    void anyOtherFailureGivesItsClass() {
        assertThat(AgentLoop.describe(new AnthropicIoException("timed out"))).isEqualTo("AnthropicIoException");
    }

    @Test
    void aDroppedOrOverloadedCallIsWorthAskingAgainAndARefusedRequestIsNot() {
        assertThat(AgentLoop.passing(new AnthropicIoException("reset"))).isTrue();
        assertThat(AgentLoop.passing(new IllegalStateException("stream ended early")))
                .isTrue();
        assertThat(AgentLoop.passing(com.anthropic.errors.InternalServerException.builder()
                        .statusCode(529)
                        .headers(Headers.builder().build())
                        .body(JsonValue.from(Map.of()))
                        .build()))
                .isTrue();
        assertThat(AgentLoop.passing(BadRequestException.builder()
                        .headers(Headers.builder().build())
                        .body(JsonValue.from(Map.of()))
                        .build()))
                .isFalse();
    }

    @Test
    void theCauseNamesTheFailureAndErrorTypeOnly() {
        BadRequestException e = BadRequestException.builder()
                .headers(Headers.builder().build())
                .body(JsonValue.from(Map.of(
                        "type", "error", "error", Map.of("type", "invalid_request_error", "message", "quoting"))))
                .build();

        assertThat(AgentLoop.cause(e)).isEqualTo("BadRequestException · invalid_request_error");
    }
}
