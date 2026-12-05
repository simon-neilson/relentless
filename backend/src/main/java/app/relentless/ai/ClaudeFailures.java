package app.relentless.ai;

import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicRetryableException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.SseException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/** What a failed Claude call was, for the logs and the owner's Problems list, and whether to ask again. */
final class ClaudeFailures {

    private ClaudeFailures() {}

    /**
     * What went wrong with a Claude call, for the logs: the exception, and for an API error its
     * status, error type and request id, so a failure can be traced in the Claude Console. The API's
     * message is left out, because it can quote the request (NFR-OBS-01).
     */
    static String describe(RuntimeException e) {
        if (e instanceof AnthropicServiceException api) {
            return e.getClass().getSimpleName()
                    + " status=" + api.statusCode()
                    + " type=" + api.errorType().map(Object::toString).orElse("none")
                    + " request=" + api.requestId().orElse("none");
        }
        return e.getClass().getSimpleName();
    }

    /**
     * Whether a failed Claude call is worth asking once more: the connection dropped, the stream was
     * cut off, or Claude was overloaded, rate limited or had a server error. A request Claude
     * refused as it was (a 4xx) would fail the same way again.
     */
    static boolean passing(RuntimeException e) {
        if (e instanceof SseException) {
            return true;
        }
        if (e instanceof AnthropicServiceException api) {
            int status = api.statusCode();
            return status == 408 || status == 429 || status >= 500;
        }
        // The connection, or a stream that ended before its last event.
        return e instanceof AnthropicIoException
                || e instanceof AnthropicRetryableException
                || !(e instanceof AnthropicException);
    }

    /**
     * What went wrong, for the owner's Problems list (FR-ADM-15): the kind of failure, the API's
     * error type and, for a request the API refused, which of the known refusals it was. Never
     * anything from the request or the answer: the API's message is only matched, never copied.
     */
    static String cause(RuntimeException e) {
        if (e instanceof AnthropicServiceException api) {
            return e.getClass().getSimpleName()
                    + api.errorType().map(t -> " · " + t).orElse("")
                    + refusal(api).map(r -> " · " + r).orElse("");
        }
        return e.getClass().getSimpleName();
    }

    /**
     * The API's messages for a refused request, as fixed labels. A 400 alone can't tell a broken
     * history from a usage limit, and the API's message, which can quote the request, mustn't be
     * kept, so it's matched against the refusals that are known and only the label is kept.
     */
    private static final List<Map.Entry<Pattern, String>> REFUSALS = List.of(
            Map.entry(Pattern.compile("tool_use.{0,40}without.{0,10}tool_result"), "tool call without its result"),
            Map.entry(Pattern.compile("tool_result.{0,80}tool_use"), "tool result without its call"),
            Map.entry(Pattern.compile("prompt is too long|too many tokens|context window"), "conversation too long"),
            Map.entry(Pattern.compile("must be non-empty|non-whitespace"), "empty message"),
            Map.entry(Pattern.compile("signature"), "thinking block not accepted"),
            Map.entry(Pattern.compile("roles must alternate|must use the .user. role"), "messages out of order"),
            Map.entry(Pattern.compile("credit balance|usage limit|spend limit"), "account limit"),
            Map.entry(Pattern.compile("image"), "image not accepted"),
            Map.entry(Pattern.compile("model"), "model not accepted"));

    static Optional<String> refusal(AnthropicServiceException api) {
        if (api.statusCode() != 400 && api.statusCode() != 413) {
            return Optional.empty();
        }
        String message = String.valueOf(api.getMessage()).toLowerCase(Locale.ROOT);
        return REFUSALS.stream()
                .filter(r -> r.getKey().matcher(message).find())
                .map(Map.Entry::getValue)
                .findFirst()
                .or(() -> Optional.of("other refusal"));
    }
}
