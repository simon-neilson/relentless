package app.relentless.auth;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.Jwts;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

/**
 * Sign-in through the browser (D58): Microsoft, and Apple outside the iPhone. Each test walks the
 * browser's steps (start, the provider's post back, the ticket) with the fake providers.
 */
class BrowserSignInIntegrationTest extends IntegrationTest {

    private static final String VERIFIER = "v".repeat(43);
    private static final String WEB_CLIENT = "web/1.0";

    @Autowired
    private FakeAppleSignIn apple;

    // --- Microsoft ---

    @Test
    void aNewMicrosoftAccountWithAnInviteGetsAnAccountAndIsSignedInAgainWithout() {
        String subject = newSubject();
        String email = TestApi.uniqueEmail();

        MvcTestResult result = appSignIn(microsoftTicket(subject, email, true), api.newInviteCode(), null);

        assertThat(result).hasStatusOk();
        UUID userId = userId(result);
        assertThat(ownerJdbc()
                        .queryForMap(
                                "select email, google_subject, microsoft_subject from app.app_user where id = ?",
                                userId))
                .containsEntry("email", email)
                .containsEntry("google_subject", null)
                .containsEntry("microsoft_subject", subject);

        MvcTestResult again = appSignIn(microsoftTicket(subject, email, true), null, null);
        assertThat(again).hasStatusOk();
        assertThat(userId(again)).isEqualTo(userId);
    }

    @Test
    void aMicrosoftAccountWithoutARelentlessAccountNeedsAnInvite() {
        assertThat(appSignIn(microsoftTicket(newSubject(), TestApi.uniqueEmail(), true), null, null))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void aVouchedForEmailLinksTheExistingAccountBesideGoogle() {
        TestUser user = api.registerUser();

        MvcTestResult result =
                appSignIn(microsoftTicket(newSubject(), user.email().toUpperCase(), true), null, null);

        assertThat(result).hasStatusOk();
        assertThat(userId(result)).isEqualTo(user.id());
        assertThat(api.signInWithGoogle(TestApi.googleToken(user), null))
                .as("Google still works")
                .hasStatusOk();
        assertThat(auditActions(user.id())).contains("AUTH_MICROSOFT_LINKED");
        JsonNode methods = api.body(api.get("/api/v1/auth/methods", user.accessToken()));
        assertThat(methods.get("google").booleanValue()).isTrue();
        assertThat(methods.get("microsoft").booleanValue()).isTrue();
        assertThat(methods.get("apple").booleanValue()).isFalse();
    }

    @Test
    void anEmailMicrosoftDoesntVouchForNeverLinksNorMakesAnAccount() {
        TestUser user = api.registerUser();

        assertThat(appSignIn(microsoftTicket(newSubject(), user.email(), false), null, null))
                .as("no link by an unverified email")
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(appSignIn(microsoftTicket(newSubject(), TestApi.uniqueEmail(), false), api.newInviteCode(), null))
                .as("no account on an unverified email")
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void aSignedInUserLinksAMicrosoftAccountWhateverItsEmail() {
        TestUser user = api.registerUser();
        TestUser other = api.registerUser();
        String subject = newSubject();

        assertThat(link(user.accessToken(), microsoftTicket(subject, "someone@example.com", false)))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(link(user.accessToken(), microsoftTicket(subject, "someone@example.com", false)))
                .as("safe to repeat")
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(link(other.accessToken(), microsoftTicket(subject, "someone@example.com", false)))
                .as("never moved to another account")
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(link(null, microsoftTicket(newSubject(), "x@example.com", true)))
                .hasStatus(HttpStatus.UNAUTHORIZED);

        MvcTestResult signIn = appSignIn(microsoftTicket(subject, "someone@example.com", false), null, null);
        assertThat(userId(signIn)).isEqualTo(user.id());
    }

    // --- The ticket ---

    @Test
    void onlyTheClientThatStartedCanUseTheTicket() {
        String email = TestApi.uniqueEmail();
        String ticket = microsoftTicket(newSubject(), email, true);

        assertThat(appSignIn(ticket, api.newInviteCode(), "w".repeat(43)))
                .as("another verifier")
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(appSignIn(ticket.substring(0, ticket.length() - 4) + "AAAA", api.newInviteCode(), null))
                .as("a changed ticket")
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(webSignIn(ticket)).as("an app's ticket on the web").hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void cancellingAndBadTokensGoBackWithAnError() {
        Map<String, String> started = start("microsoft", "app");

        URI cancelled = callback("microsoft", Map.of("state", started.get("state"), "error", "access_denied"));
        assertThat(cancelled.toString()).isEqualTo("relentless-auth://signed-in?error=cancelled");

        URI bad = callback("microsoft", Map.of("state", started.get("state"), "id_token", "not-a-token"));
        assertThat(bad.toString()).isEqualTo("relentless-auth://signed-in?error=failed");

        URI forged = callback("microsoft", Map.of("state", "forged", "id_token", "x"));
        assertThat(forged.toString()).isEqualTo("/#signin-error=failed");

        URI otherProvider = callback(
                "apple",
                Map.of(
                        "state",
                        started.get("state"),
                        "id_token",
                        FakeAppleSignIn.token(newSubject(), TestApi.uniqueEmail(), true, false, started.get("nonce"))));
        assertThat(otherProvider.toString()).as("a state for another provider").endsWith("error=failed");
    }

    @Test
    void startSendsTheBrowserToMicrosoftForAnyKindOfAccount() {
        MvcTestResult result = mvc.get()
                .uri("/api/v1/auth/browser/microsoft/start?client=web&challenge="
                        + BrowserSignInService.challenge(VERIFIER))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.SEE_OTHER);
        URI location = URI.create(result.getResponse().getHeader(HttpHeaders.LOCATION));
        assertThat(location.getHost()).isEqualTo("login.microsoftonline.com");
        assertThat(location.getPath()).isEqualTo("/common/oauth2/v2.0/authorize");
        Map<String, String> query = query(location);
        assertThat(query)
                .containsEntry("client_id", "test-microsoft-client")
                .containsEntry("response_mode", "form_post")
                .containsEntry("redirect_uri", "http://localhost/api/v1/auth/browser/microsoft/callback");

        MvcTestResult noChallenge =
                mvc.get().uri("/api/v1/auth/browser/microsoft/start?client=app").exchange();
        assertThat(noChallenge.getResponse().getHeader(HttpHeaders.LOCATION))
                .isEqualTo("relentless-auth://signed-in?error=failed");
    }

    @Test
    void theProvidersSayWhatsSetUp() {
        JsonNode providers = api.body(api.get("/api/v1/auth/providers", null));
        assertThat(providers.get("microsoft").booleanValue()).isTrue();
        assertThat(providers.get("appleInBrowser").booleanValue()).isTrue();
    }

    // --- Apple through the browser ---

    @Test
    void appleThroughTheBrowserMakesAnAccountKeepsTheTokenAndOffersTheName() {
        String subject = newSubject();

        MvcTestResult result = appSignIn(
                appleTicket(
                        subject, TestApi.uniqueEmail(), "code-web-" + subject, "{\"name\":{\"firstName\":\"Sam\"}}"),
                api.newInviteCode(),
                null);

        assertThat(result).hasStatusOk();
        UUID userId = userId(result);
        assertThat(ownerJdbc()
                        .queryForMap(
                                "select apple_subject, preferred_name, apple_refresh_token is not null as kept"
                                        + " from app.app_user where id = ?",
                                userId))
                .containsEntry("apple_subject", subject)
                .containsEntry("preferred_name", "Sam")
                .containsEntry("kept", true);
    }

    @Test
    void withoutItsKeyAppleIsOffInTheBrowserToo() {
        apple.setAvailable(false);
        try {
            assertThat(start("apple", "app").get("error")).isEqualTo("unavailable");
        } finally {
            apple.setAvailable(true);
        }
    }

    // --- The web ---

    @Test
    void theWebSignsInAnExistingAccountWithACookieButNeverMakesOne() {
        String subject = newSubject();
        String email = TestApi.uniqueEmail();
        appSignIn(microsoftTicket(subject, email, true), api.newInviteCode(), null);

        MvcTestResult web = webSignIn(webMicrosoftTicket(subject, email));
        assertThat(web).hasStatusOk();
        assertThat(web.getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains("HttpOnly");

        assertThat(webSignIn(webMicrosoftTicket(newSubject(), TestApi.uniqueEmail())))
                .hasStatus(HttpStatus.FORBIDDEN);
    }

    // --- Deleting ---

    @Test
    void aMicrosoftAccountConfirmsDeletionWithAFreshMicrosoftSignIn() {
        String subject = newSubject();
        String email = TestApi.uniqueEmail();
        String accessToken = api.body(appSignIn(microsoftTicket(subject, email, true), api.newInviteCode(), null))
                .get("accessToken")
                .stringValue();

        assertThat(api.delete(
                        "/api/v1/me",
                        accessToken,
                        Map.of(
                                "browserTicket",
                                microsoftTicket(newSubject(), TestApi.uniqueEmail(), true),
                                "browserVerifier",
                                VERIFIER)))
                .as("another Microsoft account")
                .hasStatus(HttpStatus.FORBIDDEN);

        assertThat(api.delete(
                        "/api/v1/me",
                        accessToken,
                        Map.of("browserTicket", microsoftTicket(subject, email, true), "browserVerifier", VERIFIER)))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(appSignIn(microsoftTicket(subject, email, true), null, null)).hasStatus(HttpStatus.FORBIDDEN);
    }

    // --- Helpers ---

    private String microsoftTicket(String subject, String email, boolean verified) {
        return ticket(
                "microsoft",
                "app",
                nonce -> Map.of("id_token", FakeMicrosoftIdTokens.token(subject, email, verified, nonce)));
    }

    private String webMicrosoftTicket(String subject, String email) {
        return ticket(
                "microsoft",
                "web",
                nonce -> Map.of("id_token", FakeMicrosoftIdTokens.token(subject, email, true, nonce)));
    }

    private String appleTicket(String subject, String email, String code, String user) {
        return ticket(
                "apple",
                "app",
                nonce -> Map.of(
                        "id_token",
                        FakeAppleSignIn.token(subject, email, true, false, nonce),
                        "code",
                        code,
                        "user",
                        user));
    }

    /** Walks the browser's steps and returns the ticket that comes back. */
    private String ticket(String provider, String client, Function<String, Map<String, String>> answer) {
        Map<String, String> started = start(provider, client);
        Map<String, String> form = new HashMap<>(answer.apply(started.get("nonce")));
        form.put("state", started.get("state"));
        URI back = callback(provider, form);
        String ticket = "app".equals(client)
                ? query(back).get("ticket")
                : back.getFragment().substring("signin-ticket=".length());
        assertThat(ticket).as(back.toString()).isNotBlank();
        return ticket;
    }

    /** The query the server sends the browser on with: to the provider, or back with an error. */
    private Map<String, String> start(String provider, String client) {
        MvcTestResult result = mvc.get()
                .uri("/api/v1/auth/browser/" + provider + "/start?client=" + client + "&challenge="
                        + BrowserSignInService.challenge(VERIFIER))
                .exchange();
        assertThat(result).hasStatus(HttpStatus.SEE_OTHER);
        return query(URI.create(result.getResponse().getHeader(HttpHeaders.LOCATION)));
    }

    private URI callback(String provider, Map<String, String> form) {
        var request = mvc.post()
                .uri("/api/v1/auth/browser/" + provider + "/callback")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED);
        form.forEach((name, value) -> request.param(name, value));
        MvcTestResult result = request.exchange();
        assertThat(result).hasStatus(HttpStatus.SEE_OTHER);
        return URI.create(result.getResponse().getHeader(HttpHeaders.LOCATION));
    }

    private MvcTestResult appSignIn(String ticket, String inviteCode, String verifier) {
        Map<String, Object> body = new HashMap<>();
        body.put("ticket", ticket);
        body.put("verifier", verifier == null ? VERIFIER : verifier);
        body.put("timezone", TestApi.TIMEZONE);
        if (inviteCode != null) {
            body.put("inviteCode", inviteCode);
        }
        return api.post("/api/v1/auth/browser/sign-in", null, body);
    }

    private MvcTestResult link(String accessToken, String ticket) {
        return api.post("/api/v1/auth/browser/link", accessToken, Map.of("ticket", ticket, "verifier", VERIFIER));
    }

    private MvcTestResult webSignIn(String ticket) {
        return mvc.post()
                .uri("/api/v1/auth/web/browser")
                .header(WebAuthController.CLIENT_HEADER, WEB_CLIENT)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of(
                        "ticket", ticket, "verifier", VERIFIER, "timezone", TestApi.TIMEZONE, "sharedComputer", false)))
                .exchange();
    }

    private static Map<String, String> query(URI uri) {
        Map<String, String> query = new HashMap<>();
        UriComponentsBuilder.fromUri(uri)
                .build()
                .getQueryParams()
                .forEach((name, values) ->
                        query.put(name, java.net.URLDecoder.decode(values.getFirst(), StandardCharsets.UTF_8)));
        return query;
    }

    private static String newSubject() {
        return "tenant/" + UUID.randomUUID();
    }

    private UUID userId(MvcTestResult result) {
        return UUID.fromString(Jwts.claims(api.body(result).get("accessToken").stringValue())
                .get("sub")
                .stringValue());
    }

    private static List<String> auditActions(UUID userId) {
        return ownerJdbc()
                .queryForList("select action from app.audit_event where user_id = ? order by at", String.class, userId);
    }
}
