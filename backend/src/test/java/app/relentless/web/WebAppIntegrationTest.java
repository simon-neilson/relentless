package app.relentless.web;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** The web app served from the API's own address (SPEC §8.8, §9.3, D36). */
class WebAppIntegrationTest extends IntegrationTest {

    private static final String PAGE = "<!doctype html><title>Relentless</title><div id=\"root\"></div>";
    private static final Path WEB_DIR = builtWebApp();

    @DynamicPropertySource
    static void webApp(DynamicPropertyRegistry registry) {
        registry.add("relentless.web.dir", WEB_DIR::toString);
    }

    @Test
    void theRootServesThePageWithTheBrowserControls() {
        MvcTestResult root = api.get("/", null);
        assertThat(root).hasStatusOk().hasForwardedUrl("/index.html");

        MvcTestResult result = api.get("/index.html", null);
        assertThat(result).hasStatusOk();
        assertThat(api.text(result)).isEqualTo(PAGE);
        assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-cache");
        assertThat(root.getResponse().getHeader("Content-Security-Policy"))
                .isEqualTo(WebPageSecurityConfig.CONTENT_SECURITY_POLICY)
                .contains("script-src 'self' https://accounts.google.com/gsi/client", "frame-ancestors 'none'");
        assertThat(root.getResponse().getHeader("Referrer-Policy")).isEqualTo("strict-origin");
        assertThat(root.getResponse().getHeader("Permissions-Policy")).contains("camera=()");
        assertThat(root.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(root.getResponse().getHeader("X-Frame-Options")).isEqualTo("DENY");
    }

    @Test
    void theWebAppsOwnAddressesServeThePage() {
        MvcTestResult result = api.get("/trends/weight", null);

        assertThat(result).hasStatusOk();
        assertThat(api.text(result)).isEqualTo(PAGE);
        assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-cache");
    }

    @Test
    void hashedAssetsAreKeptForAYear() {
        MvcTestResult result = api.get("/assets/index-abc123.js", null);

        assertThat(result).hasStatusOk();
        assertThat(api.text(result)).isEqualTo("console.log('relentless')");
        assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL))
                .isEqualTo("max-age=31536000, public, immutable");
    }

    @Test
    void aMissingAssetIsNotFoundRatherThanThePage() {
        assertThat(api.get("/assets/index-gone.js", null)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void otherFilesAreServedAndCheckedOnEveryLoad() {
        MvcTestResult result = api.get("/favicon.svg", null);

        assertThat(result).hasStatusOk();
        assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-cache");
    }

    @Test
    void theApiNeverFallsBackToThePage() {
        assertThat(api.get("/api/v1/no-such-thing", null)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.get("/api/v1/me", null)).hasStatus(HttpStatus.UNAUTHORIZED);

        String accessToken = api.registerUser().accessToken();
        MvcTestResult unknown = api.get("/api/v1/no-such-thing", accessToken);
        assertThat(unknown).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.text(unknown)).doesNotContain("<!doctype html>");
        assertThat(unknown.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).contains("no-store");
    }

    @Test
    void theHealthCheckAndApiDocsAreUnchanged() {
        assertThat(api.get("/actuator/health", null)).hasStatusOk();
        assertThat(api.body(api.get("/v3/api-docs", null)).has("paths")).isTrue();
    }

    @Test
    void writesOutsideTheApiAreNotThePagesToTake() {
        MvcTestResult result = api.post("/trends/weight", null, Map.of());

        assertThat(result.getResponse().getStatus()).isIn(401, 403, 404, 405);
        assertThat(api.text(result)).doesNotContain("<!doctype html>");
    }

    private static Path builtWebApp() {
        try {
            Path dir = Files.createTempDirectory("relentless-web");
            Files.writeString(dir.resolve("index.html"), PAGE);
            Files.writeString(dir.resolve("favicon.svg"), "<svg xmlns=\"http://www.w3.org/2000/svg\"/>");
            Files.createDirectories(dir.resolve("assets"));
            Files.writeString(dir.resolve("assets/index-abc123.js"), "console.log('relentless')");
            dir.toFile().deleteOnExit();
            return dir;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
