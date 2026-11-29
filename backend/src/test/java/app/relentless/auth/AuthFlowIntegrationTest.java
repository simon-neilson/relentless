package app.relentless.auth;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.common.web.CurrentUser;
import app.relentless.support.IntegrationTest;
import app.relentless.support.Jwts;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** FR-ACC-01, FR-ACC-02 and the authentication controls in SPEC §9.3. */
class AuthFlowIntegrationTest extends IntegrationTest {

    @Autowired
    private InviteService invites;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Test
    void registeringWithAnInviteSignsTheUserIn() {
        String email = TestApi.uniqueEmail();

        MvcTestResult result = api.register(api.newInviteCode(), email, TestApi.PASSWORD);

        assertThat(result).hasStatus(HttpStatus.CREATED);
        JsonNode tokens = api.body(result);
        assertThat(tokens.get("tokenType").stringValue()).isEqualTo("Bearer");
        assertThat(tokens.get("expiresIn").longValue()).isEqualTo(900);
        assertThat(tokens.get("refreshToken").stringValue()).isNotBlank();
        MvcTestResult me = api.get("/api/v1/me", tokens.get("accessToken").stringValue());
        assertThat(me).hasStatusOk();
        assertThat(api.body(me).get("email").stringValue()).isEqualTo(email);
    }

    @Test
    void accessTokensLastFifteenMinutesAndNameTheSession() {
        TestUser user = api.registerUser();

        JsonNode claims = Jwts.claims(user.accessToken());

        assertThat(claims.get("exp").longValue() - claims.get("iat").longValue())
                .isEqualTo(900);
        assertThat(claims.get("iss").stringValue()).isEqualTo("relentless");
        JsonNode audience = claims.get("aud"); // a single audience may be written as a plain string
        assertThat(audience.isArray() ? audience.get(0).stringValue() : audience.stringValue())
                .isEqualTo("relentless-api");
        assertThat(claims.get("sub").stringValue()).isEqualTo(user.id().toString());
        assertThat(claims.get(CurrentUser.SESSION_CLAIM).stringValue()).isNotBlank();
    }

    @Test
    void anInviteWorksOnlyOnce() {
        String code = api.newInviteCode();
        assertThat(api.register(code, TestApi.uniqueEmail(), TestApi.PASSWORD)).hasStatus(HttpStatus.CREATED);

        assertThat(api.register(code, TestApi.uniqueEmail(), TestApi.PASSWORD)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void invitesMatchIgnoringCaseAndDashes() {
        String code = api.newInviteCode().toLowerCase().replace("-", " ");

        assertThat(api.register(code, TestApi.uniqueEmail(), TestApi.PASSWORD)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void expiredAndUnknownInvitesAreRefused() {
        String expired = invites.mint(Duration.ofMinutes(-1)).code();

        assertThat(api.register(expired, TestApi.uniqueEmail(), TestApi.PASSWORD))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.register("AAAAA-BBBBB-CCCCC-DDDDD", TestApi.uniqueEmail(), TestApi.PASSWORD))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void anEmailCanOnlyRegisterOnceIgnoringCase() {
        TestUser user = api.registerUser();

        MvcTestResult again = api.register(api.newInviteCode(), user.email().toUpperCase(), TestApi.PASSWORD);

        assertThat(again).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void registrationValidatesTheRequestWithoutEchoingIt() {
        MvcTestResult result = api.register(api.newInviteCode(), "not-an-email", "short-pw");

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.body(result).get("errors").findValuesAsString("field")).contains("email", "password");
        assertThat(api.text(result)).doesNotContain("short-pw", "not-an-email");
    }

    @Test
    void passwordsAreStoredAsArgon2idHashes() {
        TestUser user = api.registerUser();

        String hash = ownerJdbc()
                .queryForObject("select password_hash from app.app_user where id = ?", String.class, user.id());

        assertThat(hash).startsWith("$argon2id$").doesNotContain(TestApi.PASSWORD);
    }

    @Test
    void signingInWithTheRightPasswordIssuesTokens() {
        TestUser user = api.registerUser();

        MvcTestResult result = api.login(user.email().toUpperCase(), TestApi.PASSWORD);

        assertThat(result).hasStatusOk();
        assertThat(api.get("/api/v1/me", api.body(result).get("accessToken").stringValue()))
                .hasStatusOk();
    }

    @Test
    void wrongPasswordsAndUnknownEmailsGetTheSameAnswer() {
        TestUser user = api.registerUser();

        MvcTestResult wrongPassword = api.login(user.email(), "not the password at all");
        MvcTestResult unknownEmail = api.login(TestApi.uniqueEmail(), TestApi.PASSWORD);

        assertThat(wrongPassword).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(unknownEmail).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.body(wrongPassword).get("detail"))
                .isEqualTo(api.body(unknownEmail).get("detail"));
        assertThat(auditActions(user.id())).contains("AUTH_LOGIN_FAILED");
    }

    @Test
    void signInIsRateLimitedPerAccount() {
        TestUser user = api.registerUser();
        for (int i = 0; i < 5; i++) {
            assertThat(api.login(user.email(), "wrong password " + i)).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        MvcTestResult blocked = api.login(user.email(), TestApi.PASSWORD);

        assertThat(blocked).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(blocked.getResponse().getHeader(HttpHeaders.RETRY_AFTER)).isEqualTo("900");
    }

    @Test
    void refreshingRotatesTheRefreshToken() {
        TestUser user = api.registerUser();

        MvcTestResult result = api.refresh(user.refreshToken());

        assertThat(result).hasStatusOk();
        JsonNode tokens = api.body(result);
        assertThat(tokens.get("refreshToken").stringValue()).isNotEqualTo(user.refreshToken());
        assertThat(Jwts.claims(tokens.get("accessToken").stringValue()).get(CurrentUser.SESSION_CLAIM))
                .isEqualTo(Jwts.claims(user.accessToken()).get(CurrentUser.SESSION_CLAIM));
        assertThat(api.get("/api/v1/me", tokens.get("accessToken").stringValue()))
                .hasStatusOk();
    }

    @Test
    void reusingARefreshTokenRevokesTheWholeSession() {
        TestUser user = api.registerUser();
        JsonNode rotated = api.body(api.refresh(user.refreshToken()));

        MvcTestResult reuse = api.refresh(user.refreshToken());

        assertThat(reuse).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.refresh(rotated.get("refreshToken").stringValue())).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.get("/api/v1/me", rotated.get("accessToken").stringValue()))
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.get("/api/v1/me", user.accessToken())).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(auditActions(user.id())).contains("AUTH_REFRESH_TOKEN_REUSED");
    }

    @Test
    void reuseOnlyRevokesThatSession() {
        TestUser user = api.registerUser();
        JsonNode otherSession = api.body(api.login(user.email(), TestApi.PASSWORD));
        api.refresh(user.refreshToken());

        api.refresh(user.refreshToken());

        assertThat(api.get("/api/v1/me", otherSession.get("accessToken").stringValue()))
                .hasStatusOk();
        assertThat(api.refresh(otherSession.get("refreshToken").stringValue())).hasStatusOk();
    }

    @Test
    void expiredRefreshTokensAreRefused() {
        TestUser user = api.registerUser();
        ownerJdbc()
                .update(
                        "update app.refresh_token set expires_at = now() - interval '1 minute' where user_id = ?",
                        user.id());

        assertThat(api.refresh(user.refreshToken())).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void unknownRefreshTokensAreRefused() {
        assertThat(api.refresh("not-a-real-refresh-token")).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void signingOutEndsTheSessionAndItsAccessTokens() {
        TestUser user = api.registerUser();
        JsonNode otherSession = api.body(api.login(user.email(), TestApi.PASSWORD));

        assertThat(api.logout(user.refreshToken())).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(api.refresh(user.refreshToken())).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.get("/api/v1/me", user.accessToken())).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.get("/api/v1/me", otherSession.get("accessToken").stringValue()))
                .hasStatusOk();
        assertThat(auditActions(user.id())).contains("AUTH_LOGGED_OUT");
    }

    @Test
    void signingOutWithAnUnknownTokenIsHarmless() {
        assertThat(api.logout("not-a-real-refresh-token")).hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void theApiNeedsAValidAccessToken() {
        TestUser user = api.registerUser();
        String sessionId =
                Jwts.claims(user.accessToken()).get(CurrentUser.SESSION_CLAIM).stringValue();
        Instant now = Instant.now();

        assertThat(api.get("/api/v1/me", null)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.get("/api/v1/me", "not.a.jwt")).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.get(
                        "/api/v1/me",
                        token(user.id(), sessionId, "relentless-api", now.minusSeconds(1200), now.minusSeconds(300))))
                .as("expired")
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.get("/api/v1/me", token(user.id(), sessionId, "another-api", now, now.plusSeconds(600))))
                .as("wrong audience")
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.get(
                        "/api/v1/me",
                        token(user.id(), UUID.randomUUID().toString(), "relentless-api", now, now.plusSeconds(600))))
                .as("unknown session")
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.get("/api/v1/me", token(user.id(), sessionId, "relentless-api", now, now.plusSeconds(600))))
                .as("valid")
                .hasStatusOk();
    }

    @Test
    void tokensSignedWithAnotherKeyAreRefused() {
        TestUser user = api.registerUser();
        String[] parts = user.accessToken().split("\\.");
        String forged = parts[0] + "." + parts[1] + "." + "c2lnbmVkLXdpdGgtYW5vdGhlci1rZXk";

        assertThat(api.get("/api/v1/me", forged)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void registrationAndSignInAreAudited() {
        TestUser user = api.registerUser();
        api.login(user.email(), TestApi.PASSWORD);

        assertThat(auditActions(user.id())).contains("AUTH_REGISTERED", "AUTH_LOGGED_IN");
    }

    private String token(UUID userId, String sessionId, String audience, Instant issuedAt, Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("relentless")
                .audience(List.of(audience))
                .subject(userId.toString())
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim(CurrentUser.SESSION_CLAIM, sessionId)
                .build();
        return jwtEncoder
                .encode(JwtEncoderParameters.from(
                        JwsHeader.with(MacAlgorithm.HS512).build(), claims))
                .getTokenValue();
    }

    private static List<String> auditActions(UUID userId) {
        return ownerJdbc()
                .queryForList("select action from app.audit_event where user_id = ? order by at", String.class, userId);
    }
}
