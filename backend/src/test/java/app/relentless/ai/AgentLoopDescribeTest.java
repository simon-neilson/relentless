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

        String described = ClaudeFailures.describe(e);

        assertThat(described)
                .startsWith("BadRequestException status=400")
                .contains("type=invalid_request_error")
                .contains("request=req_test")
                .doesNotContain("quoting");
    }

    @Test
    void anyOtherFailureGivesItsClass() {
        assertThat(ClaudeFailures.describe(new AnthropicIoException("timed out")))
                .isEqualTo("AnthropicIoException");
    }

    @Test
    void aDroppedOrOverloadedCallIsWorthAskingAgainAndARefusedRequestIsNot() {
        assertThat(ClaudeFailures.passing(new AnthropicIoException("reset"))).isTrue();
        assertThat(ClaudeFailures.passing(new IllegalStateException("stream ended early")))
                .isTrue();
        assertThat(ClaudeFailures.passing(com.anthropic.errors.InternalServerException.builder()
                        .statusCode(529)
                        .headers(Headers.builder().build())
                        .body(JsonValue.from(Map.of()))
                        .build()))
                .isTrue();
        assertThat(ClaudeFailures.passing(BadRequestException.builder()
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

        assertThat(ClaudeFailures.cause(e)).isEqualTo("BadRequestException · invalid_request_error · other refusal");
    }

    @Test
    void aRefusedRequestNamesWhichKnownRefusalItWasWithoutTheApisWords() {
        assertThat(ClaudeFailures.cause(refused("messages.4: `tool_use` ids were found without `tool_result` blocks"
                        + " immediately after: toolu_test. Each `tool_use` block must have a corresponding"
                        + " `tool_result` block in the next message.")))
                .isEqualTo("BadRequestException · invalid_request_error · tool call without its result");
        assertThat(ClaudeFailures.cause(refused("prompt is too long: 1 tokens > 0 maximum")))
                .isEqualTo("BadRequestException · invalid_request_error · conversation too long");
        assertThat(ClaudeFailures.cause(refused("Your credit balance is too low to access the API.")))
                .isEqualTo("BadRequestException · invalid_request_error · account limit");
        assertThat(ClaudeFailures.cause(refused("messages: text content blocks must be non-empty")))
                .isEqualTo("BadRequestException · invalid_request_error · empty message");
        assertThat(ClaudeFailures.cause(refused("a person's own words that say nothing known")))
                .isEqualTo("BadRequestException · invalid_request_error · other refusal")
                .doesNotContain("words");
    }

    private static BadRequestException refused(String message) {
        return BadRequestException.builder()
                .headers(Headers.builder().build())
                .body(JsonValue.from(
                        Map.of("type", "error", "error", Map.of("type", "invalid_request_error", "message", message))))
                .build();
    }
}
