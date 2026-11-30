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
}
