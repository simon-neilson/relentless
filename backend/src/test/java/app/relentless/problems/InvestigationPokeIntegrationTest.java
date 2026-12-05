package app.relentless.problems;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import com.sun.net.httpserver.HttpServer;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * The server's poke (SPEC FR-ADM-19, D70) without a check every minute: a poke that has to wait for
 * its gap, or that didn't get through, is looked at again once the gap is up, so nothing polls the
 * database while nothing waits and an idle database can sleep.
 */
class InvestigationPokeIntegrationTest extends IntegrationTest {

    private static final Duration GAP = Duration.ofSeconds(1);

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private HttpServer server;
    private InvestigationPoke poke;
    private final List<String> bodies = new ArrayList<>();
    private final AtomicInteger refusals = new AtomicInteger();

    @BeforeEach
    void nothingWaiting() {
        ownerJdbc()
                .update("update app.investigation_poke set last_at = null, window_from = null,"
                        + " note_pending = false, problem_pending = false, last_ok_at = null,"
                        + " last_status = null, last_error = null");
    }

    @AfterEach
    void stop() {
        if (poke != null) {
            poke.stop();
        }
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void aNoteThatHasToWaitIsSentOnceItsGapIsUp() throws Exception {
        start();
        // A poke went a moment ago, so the next note waits for the gap.
        ownerJdbc().update("update app.investigation_poke set last_at = now()");

        poke.noteSent();
        // A second note meanwhile shares the look already set for when the gap is up.
        poke.noteSent();

        Thread.sleep(500);
        assertThat(sent()).isZero();
        assertThat(within(Duration.ofSeconds(15), () -> sent() == 1)).isTrue();
        assertThat(ownerJdbc().queryForObject("select note_pending from app.investigation_poke", Boolean.class))
                .isFalse();
    }

    @Test
    void aPokeThatIsRefusedIsTriedAgainOnceItsGapIsUp() throws Exception {
        refusals.set(1);
        start();

        poke.problemSeen("server_error");

        assertThat(within(Duration.ofSeconds(15), () -> sent() == 2)).isTrue();
        assertThat(ownerJdbc().queryForObject("select last_status from app.investigation_poke", Integer.class))
                .isEqualTo(200);
    }

    private void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/fire", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            synchronized (bodies) {
                bodies.add(body);
            }
            boolean refuse = refusals.getAndDecrement() > 0;
            byte[] bytes = (refuse
                            ? "{\"type\":\"error\",\"error\":{\"type\":\"api_error\",\"message\":\"down\"}}"
                            : "{}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(refuse ? 500 : 200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/fire";
        poke = new InvestigationPoke(
                entityManager,
                transactionManager,
                JsonMapper.builder().build(),
                url,
                "not-a-token",
                "a-beta",
                GAP,
                GAP);
    }

    private int sent() {
        synchronized (bodies) {
            return bodies.size();
        }
    }

    private static boolean within(Duration limit, BooleanSupplier done) throws InterruptedException {
        long until = System.nanoTime() + limit.toNanos();
        while (System.nanoTime() < until) {
            if (done.getAsBoolean()) {
                return true;
            }
            Thread.sleep(100);
        }
        return done.getAsBoolean();
    }
}
