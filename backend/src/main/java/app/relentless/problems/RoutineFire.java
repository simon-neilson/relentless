package app.relentless.problems;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fires the owner's investigation task through its API trigger (SPEC FR-ADM-19, D70), and says what
 * came back. When the task refuses the poke's text, it's fired again without any: the run then
 * sweeps the last day, which covers the window too, so a poke is never lost to its wording.
 */
final class RoutineFire {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final HttpClient http;
    private final JsonMapper json;
    private final String url;
    private final String token;
    private final String betaHeader;

    RoutineFire(HttpClient http, JsonMapper json, String url, String token, String betaHeader) {
        this.http = http;
        this.json = json;
        this.url = url;
        this.token = token;
        this.betaHeader = betaHeader;
    }

    static HttpClient client() {
        return HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    }

    /**
     * What a fire got back: the HTTP status, and for a refusal the error's type and message as the
     * API gave them (never the token or the poke's text).
     */
    record Outcome(int status, @Nullable String error) {
        boolean ok() {
            return status / 100 == 2;
        }
    }

    /** Fires with the text, and again without it if the text is what was refused. */
    Outcome fire(String text) throws IOException, InterruptedException {
        Outcome first = send(json.writeValueAsString(Map.of("text", text)));
        if (first.ok() || !textMayBeTheProblem(first.status())) {
            return first;
        }
        Outcome bare = send("{}");
        if (bare.ok()) {
            return new Outcome(bare.status(), "sent without text; with it: " + first.status() + " " + first.error());
        }
        return bare;
    }

    /** A 400 or 422 may be the text; a sign-in, a missing task or a rate limit isn't. */
    private static boolean textMayBeTheProblem(int status) {
        return status == 400 || status == 422;
    }

    private Outcome send(String body) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(TIMEOUT)
                .header("Authorization", "Bearer " + token)
                .header("anthropic-beta", betaHeader)
                .header("anthropic-version", "2023-06-01")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        int status = response.statusCode();
        return new Outcome(status, status / 100 == 2 ? null : error(response.body()));
    }

    /** The API's error as "type: message", or the start of the body when it isn't the usual shape. */
    private String error(@Nullable String body) {
        if (body == null || body.isBlank()) {
            return "no body";
        }
        try {
            JsonNode error = json.readTree(body).path("error");
            if (error.isObject()) {
                return clip(error.path("type").asString("") + ": "
                        + error.path("message").asString(""));
            }
        } catch (RuntimeException e) {
            // Not JSON: fall through to the body's start.
        }
        return clip(body.strip());
    }

    private static String clip(String text) {
        return text.length() <= 200 ? text : text.substring(0, 200);
    }
}
