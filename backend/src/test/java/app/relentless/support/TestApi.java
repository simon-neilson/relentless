package app.relentless.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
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

    TestApi(MockMvcTester mvc, JsonMapper json, Supplier<String> newInviteCode) {
        this.mvc = mvc;
        this.json = json;
        this.newInviteCode = newInviteCode;
    }

    public String newInviteCode() {
        return newInviteCode.get();
    }

    public static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    /** Registers a new user with a fresh invite and returns them signed in. */
    public TestUser registerUser() {
        String email = uniqueEmail();
        MvcTestResult result = register(newInviteCode(), email, PASSWORD);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return TestUser.from(email, body(result));
    }

    public MvcTestResult register(String inviteCode, String email, String password) {
        return post(
                "/api/v1/auth/register",
                null,
                Map.of("inviteCode", inviteCode, "email", email, "password", password, "timezone", TIMEZONE));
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

    /** A registered user and the tokens from their latest sign-in. */
    public record TestUser(String email, UUID id, String accessToken, String refreshToken) {

        public static TestUser from(String email, JsonNode tokens) {
            return new TestUser(
                    email,
                    UUID.fromString(Jwts.claims(tokens.get("accessToken").stringValue())
                            .get("sub")
                            .stringValue()),
                    tokens.get("accessToken").stringValue(),
                    tokens.get("refreshToken").stringValue());
        }
    }
}
