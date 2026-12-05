package app.relentless.problems;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.problems.RoutineFire.Outcome;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Firing the investigation task (SPEC FR-ADM-19): a refusal says why, and a poke whose text is
 * refused goes again without it, so the run still starts.
 */
class RoutineFireTest {

    private HttpServer server;
    private final List<String> bodies = new ArrayList<>();

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void aPokeThatGetsThroughSaysSo() throws Exception {
        RoutineFire fire = answering(body -> new Reply(200, "{\"type\":\"routine_fire\"}"));

        Outcome outcome = fire.fire("New reports since then.");

        assertThat(outcome.ok()).isTrue();
        assertThat(outcome.error()).isNull();
        assertThat(bodies).containsExactly("{\"text\":\"New reports since then.\"}");
    }

    @Test
    void textThatIsRefusedIsDroppedAndThePokeSentAgain() throws Exception {
        RoutineFire fire = answering(body -> body.contains("text")
                ? new Reply(
                        400,
                        "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"message\":\"no text\"}}")
                : new Reply(200, "{}"));

        Outcome outcome = fire.fire("New reports since then.");

        assertThat(outcome.ok()).isTrue();
        assertThat(outcome.error()).isEqualTo("sent without text; with it: 400 invalid_request_error: no text");
        assertThat(bodies).hasSize(2).last().isEqualTo("{}");
    }

    @Test
    void aRefusedTokenIsNotSentAgainAndSaysWhy() throws Exception {
        RoutineFire fire = answering(body -> new Reply(
                401, "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\",\"message\":\"bad token\"}}"));

        Outcome outcome = fire.fire("New reports since then.");

        assertThat(outcome.ok()).isFalse();
        assertThat(outcome.status()).isEqualTo(401);
        assertThat(outcome.error()).isEqualTo("authentication_error: bad token");
        assertThat(bodies).hasSize(1);
    }

    private record Reply(int status, String body) {}

    private RoutineFire answering(Function<String, Reply> answer) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/fire", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            synchronized (bodies) {
                bodies.add(body);
            }
            Reply reply = answer.apply(body);
            byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(reply.status(), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/fire";
        return new RoutineFire(RoutineFire.client(), JsonMapper.builder().build(), url, "not-a-token", "a-beta");
    }
}
