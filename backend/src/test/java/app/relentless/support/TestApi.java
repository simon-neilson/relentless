package app.relentless.support;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.auth.FakeAppleSignIn;
import app.relentless.auth.FakeGoogleIdTokens;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Calls the API the way the app does, through MockMvc and the real security filters. */
public class TestApi {

    public static final String PASSWORD = "correct horse battery staple";
    public static final String TIMEZONE = "Australia/Sydney";

    private final MockMvcTester mvc;
    private final JsonMapper json;
    private final Supplier<String> newInviteCode;
    private final Consumer<TestUser> makeLegacy;

    TestApi(MockMvcTester mvc, JsonMapper json, Supplier<String> newInviteCode, Consumer<TestUser> makeLegacy) {
        this.mvc = mvc;
        this.json = json;
        this.newInviteCode = newInviteCode;
        this.makeLegacy = makeLegacy;
    }

    public String newInviteCode() {
        return newInviteCode.get();
    }

    public static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    /** Registers a new user with Google and a fresh invite, and returns them signed in. */
    public TestUser registerUser() {
        String email = uniqueEmail();
        String subject = newGoogleSubject();
        MvcTestResult result = signInWithGoogle(FakeGoogleIdTokens.token(subject, email), newInviteCode());
        assertThat(result).hasStatusOk();
        return TestUser.from(email, subject, body(result));
    }

    /**
     * A user whose account was made before Google sign-in: it has {@link #PASSWORD} and no Google
     * link yet. Returned signed in with the password.
     */
    public TestUser registerLegacyUser() {
        TestUser user = registerUser();
        makeLegacy.accept(user);
        MvcTestResult result = login(user.email(), PASSWORD);
        assertThat(result).hasStatusOk();
        return TestUser.from(user.email(), null, body(result));
    }

    public static String newGoogleSubject() {
        return "google-" + UUID.randomUUID();
    }

    /** A fresh Google ID token for the user's Google account. */
    public static String googleToken(TestUser user) {
        return FakeGoogleIdTokens.token(user.googleSubject(), user.email());
    }

    public MvcTestResult signInWithGoogle(String idToken, String inviteCode) {
        Map<String, Object> body = new HashMap<>();
        body.put("idToken", idToken);
        body.put("timezone", TIMEZONE);
        if (inviteCode != null) {
            body.put("inviteCode", inviteCode);
        }
        return post("/api/v1/auth/google", null, body);
    }

    public MvcTestResult signInWithApple(String identityToken, String authorizationCode, String inviteCode) {
        Map<String, Object> body = new HashMap<>();
        body.put("identityToken", identityToken);
        body.put("nonce", FakeAppleSignIn.NONCE);
        body.put("timezone", TIMEZONE);
        if (authorizationCode != null) {
            body.put("authorizationCode", authorizationCode);
        }
        if (inviteCode != null) {
            body.put("inviteCode", inviteCode);
        }
        return post("/api/v1/auth/apple", null, body);
    }

    public MvcTestResult linkApple(String accessToken, String identityToken, String authorizationCode) {
        Map<String, Object> body = new HashMap<>();
        body.put("identityToken", identityToken);
        body.put("nonce", FakeAppleSignIn.NONCE);
        if (authorizationCode != null) {
            body.put("authorizationCode", authorizationCode);
        }
        return post("/api/v1/auth/apple/link", accessToken, body);
    }

    public MvcTestResult linkGoogle(String accessToken, String idToken) {
        return post("/api/v1/auth/google/link", accessToken, Map.of("idToken", idToken));
    }

    public MvcTestResult login(String email, String password) {
        return post("/api/v1/auth/login", null, Map.of("email", email, "password", password));
    }

    public MvcTestResult refresh(String refreshToken) {
        return post("/api/v1/auth/refresh", null, Map.of("refreshToken", refreshToken));
    }

    public MvcTestResult logout(String refreshToken) {
        return post("/api/v1/auth/logout", null, Map.of("refreshToken", refreshToken));
    }

    public MvcTestResult get(String path, String accessToken) {
        return send(HttpMethod.GET, path, accessToken, null);
    }

    public MvcTestResult post(String path, String accessToken, Object body) {
        return send(HttpMethod.POST, path, accessToken, body);
    }

    public MvcTestResult put(String path, String accessToken, Object body) {
        return send(HttpMethod.PUT, path, accessToken, body);
    }

    public MvcTestResult patch(String path, String accessToken, Object body) {
        return send(HttpMethod.PATCH, path, accessToken, body);
    }

    public MvcTestResult delete(String path, String accessToken, Object body) {
        return send(HttpMethod.DELETE, path, accessToken, body);
    }

    public String text(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    public JsonNode body(MvcTestResult result) {
        return json.readTree(result.getResponse().getContentAsByteArray());
    }

    private MvcTestResult send(HttpMethod method, String path, String accessToken, Object body) {
        MockMvcTester.MockMvcRequestBuilder request = mvc.method(method).uri(path);
        if (accessToken != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return request.exchange();
    }

    /**
     * A registered user and the tokens from their latest sign-in.
     *
     * @param googleSubject their Google account's id, or null if the account isn't linked
     */
    public record TestUser(String email, String googleSubject, UUID id, String accessToken, String refreshToken) {

        public static TestUser from(String email, String googleSubject, JsonNode tokens) {
            return new TestUser(
                    email,
                    googleSubject,
                    UUID.fromString(Jwts.claims(tokens.get("accessToken").stringValue())
                            .get("sub")
                            .stringValue()),
                    tokens.get("accessToken").stringValue(),
                    tokens.get("refreshToken").stringValue());
        }
    }
}
