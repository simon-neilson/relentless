package app.relentless.ownai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The guarded client for a person's own AI (FR-OWN-05, FR-OWN-07), against a server on this machine. */
class ProviderHttpTest {

    private HttpServer server;
    private final AtomicInteger calls = new AtomicInteger();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/ok", exchange -> {
            calls.incrementAndGet();
            byte[] body = exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/busy-then-ok", exchange -> {
            int n = calls.incrementAndGet();
            byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(n == 1 ? 503 : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/redirect", exchange -> {
            calls.incrementAndGet();
            exchange.getResponseHeaders().add("Location", "http://169.254.169.254/latest/meta-data");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/huge", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            byte[] chunk = new byte[64 * 1024];
            for (int i = 0; i < 40; i++) {
                exchange.getResponseBody().write(chunk);
            }
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private URI url(String path) {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path);
    }

    private final ProviderHttp local = new ProviderHttp(new AddressPolicy(true), 1024 * 1024);

    @Test
    void postsJsonAndReadsTheAnswer() {
        ProviderHttp.Answer answer = local.postJson(
                "Test", url("/ok"), Map.of(), "{\"a\":1}".getBytes(StandardCharsets.UTF_8), Duration.ofSeconds(5));
        assertThat(answer.ok()).isTrue();
        assertThat(new String(answer.body(), StandardCharsets.UTF_8)).isEqualTo("{\"a\":1}");
    }

    @Test
    void aServerErrorIsRetried() {
        ProviderHttp.Answer answer =
                local.postJson("Test", url("/busy-then-ok"), Map.of(), new byte[0], Duration.ofSeconds(5));
        assertThat(answer.status()).isEqualTo(200);
        assertThat(calls).hasValue(2);
    }

    @Test
    void redirectsAreNeverFollowed() {
        ProviderHttp.Answer answer = local.get("Test", url("/redirect"), Map.of(), Duration.ofSeconds(5));
        assertThat(answer.status()).isEqualTo(302);
        assertThat(calls).hasValue(1);
    }

    @Test
    void aLongAnswerIsCutOff() {
        assertThatThrownBy(() -> local.get("Test", url("/huge"), Map.of(), Duration.ofSeconds(5)))
                .isInstanceOf(OwnAiException.class)
                .hasMessageContaining("too long");
    }

    @Test
    void thisMachineIsRefusedOutsideTests() {
        ProviderHttp guarded = new ProviderHttp(new AddressPolicy(false), 1024 * 1024);
        assertThatThrownBy(() -> guarded.get("Test", url("/ok"), Map.of(), Duration.ofSeconds(5)))
                .isInstanceOf(OwnAiException.class)
                .satisfies(e -> assertThat(((OwnAiException) e).reason()).isEqualTo(OwnAiException.Reason.BAD_ADDRESS));
        URI byName = URI.create("http://localhost:" + server.getAddress().getPort() + "/ok");
        assertThatThrownBy(() -> guarded.get("Test", byName, Map.of(), Duration.ofSeconds(5)))
                .isInstanceOf(OwnAiException.class)
                .satisfies(e -> assertThat(((OwnAiException) e).reason()).isEqualTo(OwnAiException.Reason.BAD_ADDRESS));
        assertThat(calls).hasValue(0);
    }
}
