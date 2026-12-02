package app.relentless.auth;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import jakarta.servlet.http.Cookie;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** FR-WEB-02, FR-WEB-03, FR-WEB-11 and the browser controls in SPEC §9.3. */
class WebAuthIntegrationTest extends IntegrationTest {

    private static final String CLIENT = "web/0.1.0";
    private static final String MAC_CHROME = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36"
            + " (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final String WINDOWS_FIREFOX =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0) Gecko/20100101 Firefox/133.0";

    @Test
    void anExistingAccountSignsInOnTheWebWithTheRefreshTokenOnlyInACookie() {
        TestUser user = api.registerUser();

        MvcTestResult result = webSignIn(TestApi.googleToken(user), false);

        assertThat(result).hasStatusOk();
        assertThat(api.body(result).has("refreshToken")).isFalse();
        String accessToken = api.body(result).get("accessToken").stringValue();
        assertThat(api.get("/api/v1/me", accessToken)).hasStatusOk();
        String setCookie = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie)
                .startsWith(WebAuthController.COOKIE + "=")
                .contains("Path=/api/v1/auth/web", "HttpOnly", "Secure", "SameSite=Strict", "Max-Age=2592000");
    }

    @Test
    void onASharedComputerTheCookieLastsOnlyUntilTheBrowserCloses() {
        TestUser user = api.registerUser();

        MvcTestResult result = webSignIn(TestApi.googleToken(user), true);
        assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE)).doesNotContain("Max-Age");

        MvcTestResult renewed = webRefresh(cookieValue(result));
        assertThat(renewed).hasStatusOk();
        assertThat(renewed.getResponse().getHeader(HttpHeaders.SET_COOKIE)).doesNotContain("Max-Age");
    }

    @Test
    void aGoogleAccountWithNoRelentlessAccountIsToldToStartInTheApp() {
        String token = FakeGoogleIdTokens.token(TestApi.newGoogleSubject(), TestApi.uniqueEmail());

        assertThat(webSignIn(token, false)).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void refreshSwapsTheCookieForANewOne() {
        TestUser user = api.registerUser();
        String first = cookieValue(webSignIn(TestApi.googleToken(user), false));

        MvcTestResult renewed = webRefresh(first);

        assertThat(renewed).hasStatusOk();
        String second = cookieValue(renewed);
        assertThat(second).isNotEqualTo(first);
        assertThat(api.get("/api/v1/me", api.body(renewed).get("accessToken").stringValue()))
                .hasStatusOk();
    }

    @Test
    void theWebAndTheAppCannotUseEachOthersRefreshTokens() {
        TestUser user = api.registerUser();
        String webToken = cookieValue(webSignIn(TestApi.googleToken(user), false));

        assertThat(api.post("/api/v1/auth/refresh", null, Map.of("refreshToken", webToken)))
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(webRefresh(user.refreshToken())).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void withoutTheClientHeaderTheCookieIsRefused() {
        TestUser user = api.registerUser();
        String token = cookieValue(webSignIn(TestApi.googleToken(user), false));

        MvcTestResult result = mvc.post()
                .uri("/api/v1/auth/web/refresh")
                .cookie(new Cookie(WebAuthController.COOKIE, token))
                .exchange();

        assertThat(result.getResponse().getStatus()).isIn(400, 403);
        MvcTestResult wrongClient = mvc.post()
                .uri("/api/v1/auth/web/refresh")
                .header(WebAuthController.CLIENT_HEADER, "android/1.0")
                .cookie(new Cookie(WebAuthController.COOKIE, token))
                .exchange();
        assertThat(wrongClient).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void noCookieMeansNoSession() {
        assertThat(webRefresh(null)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void signingOutEndsTheSessionAndClearsTheCookie() {
        TestUser user = api.registerUser();
        MvcTestResult signedIn = webSignIn(TestApi.googleToken(user), false);
        String token = cookieValue(signedIn);
        String accessToken = api.body(signedIn).get("accessToken").stringValue();

        MvcTestResult out = mvc.post()
                .uri("/api/v1/auth/web/logout")
                .header(WebAuthController.CLIENT_HEADER, CLIENT)
                .cookie(new Cookie(WebAuthController.COOKIE, token))
                .exchange();

        assertThat(out).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(out.getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
        assertThat(webRefresh(token)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.get("/api/v1/me", accessToken)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void apiAnswersAreNeverCached() {
        TestUser user = api.registerUser();

        MvcTestResult me = api.get("/api/v1/me", user.accessToken());

        assertThat(me.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).contains("no-store");
    }

    @Test
    void signedInDevicesListThePhoneAndEachBrowserAndCanSignOneOut() {
        TestUser user = api.registerUser();
        MvcTestResult chrome = webSignIn(TestApi.googleToken(user), false, MAC_CHROME);
        String chromeAccess = api.body(chrome).get("accessToken").stringValue();
        webSignIn(TestApi.googleToken(user), true, WINDOWS_FIREFOX);

        MvcTestResult listed = api.get("/api/v1/me/sessions", chromeAccess);

        assertThat(listed).hasStatusOk();
        JsonNode devices = api.body(listed);
        assertThat(devices).hasSize(3);
        assertThat(devices.get(0).get("label").stringValue()).isEqualTo("Chrome on macOS");
        assertThat(devices.get(0).get("current").booleanValue()).isTrue();
        assertThat(devices.get(0).get("kind").stringValue()).isEqualTo("WEB");
        assertThat(labels(devices)).containsExactlyInAnyOrder("Chrome on macOS", "Firefox on Windows", "Phone app");
        assertThat(devices.get(0).toString()).doesNotContain("Mozilla", "Intel");

        String phone = idOf(devices, "Phone app");
        assertThat(api.delete("/api/v1/me/sessions/" + phone, chromeAccess, null))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(api.get("/api/v1/me", user.accessToken())).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.refresh(user.refreshToken())).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(labels(api.body(api.get("/api/v1/me/sessions", chromeAccess))))
                .containsExactlyInAnyOrder("Chrome on macOS", "Firefox on Windows");
        assertThat(api.delete("/api/v1/me/sessions/" + phone, chromeAccess, null))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void noOneCanSignOutAnotherAccountsDevice() {
        TestUser owner = api.registerUser();
        TestUser other = api.registerUser();
        String ownerPhone = api.body(api.get("/api/v1/me/sessions", owner.accessToken()))
                .get(0)
                .get("id")
                .stringValue();

        assertThat(api.delete("/api/v1/me/sessions/" + ownerPhone, other.accessToken(), null))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.get("/api/v1/me", owner.accessToken())).hasStatusOk();
    }

    @Test
    void aRenewedSessionKeepsItsDeviceAndWhenItSignedIn() {
        TestUser user = api.registerUser();
        MvcTestResult signedIn = webSignIn(TestApi.googleToken(user), false, MAC_CHROME);
        JsonNode before = deviceLabelled(user, "Chrome on macOS");

        MvcTestResult renewed = webRefresh(cookieValue(signedIn));

        JsonNode after = deviceLabelled(user, "Chrome on macOS");
        assertThat(after.get("id")).isEqualTo(before.get("id"));
        assertThat(after.get("signedInAt")).isEqualTo(before.get("signedInAt"));
        assertThat(api.get(
                        "/api/v1/me/sessions",
                        api.body(renewed).get("accessToken").stringValue()))
                .hasStatusOk();
    }

    private JsonNode deviceLabelled(TestUser user, String label) {
        for (JsonNode device : api.body(api.get("/api/v1/me/sessions", user.accessToken()))) {
            if (device.get("label").stringValue().equals(label)) {
                return device;
            }
        }
        throw new AssertionError("No device labelled " + label);
    }

    private static List<String> labels(JsonNode devices) {
        List<String> labels = new ArrayList<>();
        devices.forEach(device -> labels.add(device.get("label").stringValue()));
        return labels;
    }

    private static String idOf(JsonNode devices, String label) {
        for (JsonNode device : devices) {
            if (device.get("label").stringValue().equals(label)) {
                return device.get("id").stringValue();
            }
        }
        throw new AssertionError("No device labelled " + label);
    }

    private MvcTestResult webSignIn(String idToken, boolean sharedComputer, String userAgent) {
        return mvc.post()
                .uri("/api/v1/auth/web/google")
                .header(WebAuthController.CLIENT_HEADER, CLIENT)
                .header(HttpHeaders.USER_AGENT, userAgent)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(
                        Map.of("idToken", idToken, "timezone", TestApi.TIMEZONE, "sharedComputer", sharedComputer)))
                .exchange();
    }

    private MvcTestResult webSignIn(String idToken, boolean sharedComputer) {
        return mvc.post()
                .uri("/api/v1/auth/web/google")
                .header(WebAuthController.CLIENT_HEADER, CLIENT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(
                        Map.of("idToken", idToken, "timezone", TestApi.TIMEZONE, "sharedComputer", sharedComputer)))
                .exchange();
    }

    private MvcTestResult webRefresh(String token) {
        var request = mvc.post().uri("/api/v1/auth/web/refresh").header(WebAuthController.CLIENT_HEADER, CLIENT);
        if (token != null) {
            request.cookie(new Cookie(WebAuthController.COOKIE, token));
        }
        return request.exchange();
    }

    private static String cookieValue(MvcTestResult result) {
        String header = result.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(header).isNotNull();
        return header.substring(header.indexOf('=') + 1, header.indexOf(';'));
    }
}
