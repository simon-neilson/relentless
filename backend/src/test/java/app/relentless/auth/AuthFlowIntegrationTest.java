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
import java.util.Map;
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

/** FR-ACC-01 (sign in with Google, invites, linking), FR-ACC-02 and the authentication controls in SPEC §9.3. */
class AuthFlowIntegrationTest extends IntegrationTest {

    @Autowired
    private InviteService invites;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Test
    void aNewGoogleAccountWithAnInviteGetsAnAccountAndIsSignedIn() {
        String email = TestApi.uniqueEmail();

        MvcTestResult result = api.signInWithGoogle(
                FakeGoogleIdTokens.token(TestApi.newGoogleSubject(), email.toUpperCase()), api.newInviteCode());

        assertThat(result).hasStatusOk();
        JsonNode tokens = api.body(result);
        assertThat(tokens.get("tokenType").stringValue()).isEqualTo("Bearer");
        assertThat(tokens.get("expiresIn").longValue()).isEqualTo(900);
        assertThat(tokens.get("refreshToken").stringValue()).isNotBlank();
        MvcTestResult me = api.get("/api/v1/me", tokens.get("accessToken").stringValue());
        assertThat(me).hasStatusOk();
        assertThat(api.body(me).get("email").stringValue()).isEqualTo(email);
    }

    @Test
    void googleAccountsWithoutARelentlessAccountNeedAnInvite() {
        String token = FakeGoogleIdTokens.token(TestApi.newGoogleSubject(), TestApi.uniqueEmail());

        assertThat(api.signInWithGoogle(token, null)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(api.signInWithGoogle(token, " ")).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void signingInWithGoogleAgainFindsTheSameAccount() {
        TestUser user = api.registerUser();

        MvcTestResult again = api.signInWithGoogle(TestApi.googleToken(user), null);

        assertThat(again).hasStatusOk();
        assertThat(Jwts.claims(api.body(again).get("accessToken").stringValue())
                        .get("sub")
                        .stringValue())
                .isEqualTo(user.id().toString());
    }

    @Test
    void theGoogleAccountIdMattersNotTheEmail() {
        TestUser user = api.registerUser();
        String sameEmailOtherGoogleAccount = FakeGoogleIdTokens.token(TestApi.newGoogleSubject(), user.email());

        assertThat(api.signInWithGoogle(sameEmailOtherGoogleAccount, null)).hasStatus(HttpStatus.CONFLICT);
        assertThat(api.signInWithGoogle(sameEmailOtherGoogleAccount, api.newInviteCode()))
                .hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void invalidGoogleTokensAreRefused() {
        assertThat(api.signInWithGoogle("not-a-google-id-token", api.newInviteCode()))
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void newAccountsNeedAnEmailGoogleHasVerified() {
        String unverified = FakeGoogleIdTokens.token(TestApi.newGoogleSubject(), TestApi.uniqueEmail(), false);

        assertThat(api.signInWithGoogle(unverified, api.newInviteCode())).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void anInviteWorksOnlyOnce() {
        String code = api.newInviteCode();
        assertThat(api.signInWithGoogle(newGoogleAccount(), code)).hasStatusOk();

        assertThat(api.signInWithGoogle(newGoogleAccount(), code)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void invitesMatchIgnoringCaseAndDashes() {
        String code = api.newInviteCode().toLowerCase().replace("-", " ");

        assertThat(api.signInWithGoogle(newGoogleAccount(), code)).hasStatusOk();
    }

    @Test
    void expiredAndUnknownInvitesAreRefused() {
        String expired = invites.mint(Duration.ofMinutes(-1)).code();

        assertThat(api.signInWithGoogle(newGoogleAccount(), expired)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.signInWithGoogle(newGoogleAccount(), "AAAAA-BBBBB-CCCCC-DDDDD"))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void googleSignInValidatesTheRequestWithoutEchoingIt() {
        MvcTestResult result = api.post(
                "/api/v1/auth/google", null, Map.of("idToken", "secret-looking-token", "timezone", "Not/AZone"));

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.body(result).get("errors").findValuesAsString("field")).contains("timezone");
        assertThat(api.text(result)).doesNotContain("secret-looking-token");
    }

    @Test
    void newGoogleAccountsHaveNoPassword() {
        TestUser user = api.registerUser();

        assertThat(ownerJdbc()
                        .queryForObject("select password_hash from app.app_user where id = ?", String.class, user.id()))
                .isNull();
        assertThat(api.login(user.email(), TestApi.PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    // Linking an account made before Google sign-in (the one-time step).

    @Test
    void aFirstGoogleSignInWithTheVerifiedEmailLinksTheOldAccountAndKeepsItsData() {
        TestUser legacy = api.registerLegacyUser();
        api.patch("/api/v1/me", legacy.accessToken(), Map.of("preferredName", "Sam"));
        String subject = TestApi.newGoogleSubject();

        MvcTestResult result = api.signInWithGoogle(
                FakeGoogleIdTokens.token(subject, legacy.email().toUpperCase()), null);

        assertThat(result).hasStatusOk();
        String accessToken = api.body(result).get("accessToken").stringValue();
        assertThat(Jwts.claims(accessToken).get("sub").stringValue())
                .isEqualTo(legacy.id().toString());
        assertThat(api.body(api.get("/api/v1/me", accessToken))
                        .get("preferredName")
                        .stringValue())
                .isEqualTo("Sam");
        assertThat(api.body(api.get("/api/v1/auth/google/link", accessToken))
                        .get("linked")
                        .booleanValue())
                .isTrue();
        assertThat(api.login(legacy.email(), TestApi.PASSWORD))
                .as("the password stops working once linked")
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(auditActions(legacy.id())).contains("AUTH_GOOGLE_LINKED");
    }

    @Test
    void anUnverifiedEmailNeverLinksAnAccount() {
        TestUser legacy = api.registerLegacyUser();

        MvcTestResult result =
                api.signInWithGoogle(FakeGoogleIdTokens.token(TestApi.newGoogleSubject(), legacy.email(), false), null);

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(api.login(legacy.email(), TestApi.PASSWORD)).hasStatusOk();
    }

    @Test
    void aSignedInUserCanLinkAGoogleAccountWithAnotherEmail() {
        TestUser legacy = api.registerLegacyUser();
        assertThat(api.body(api.get("/api/v1/auth/google/link", legacy.accessToken()))
                        .get("linked")
                        .booleanValue())
                .isFalse();
        String subject = TestApi.newGoogleSubject();

        assertThat(api.linkGoogle(legacy.accessToken(), FakeGoogleIdTokens.token(subject, TestApi.uniqueEmail())))
                .hasStatus(HttpStatus.NO_CONTENT);

        MvcTestResult signIn = api.signInWithGoogle(FakeGoogleIdTokens.token(subject, TestApi.uniqueEmail()), null);
        assertThat(signIn).hasStatusOk();
        assertThat(Jwts.claims(api.body(signIn).get("accessToken").stringValue())
                        .get("sub")
                        .stringValue())
                .isEqualTo(legacy.id().toString());
        assertThat(api.login(legacy.email(), TestApi.PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void linkingIsSafeToRepeatButNeverMovesAGoogleAccount() {
        TestUser legacy = api.registerLegacyUser();
        TestUser other = api.registerUser();
        String subject = TestApi.newGoogleSubject();
        String token = FakeGoogleIdTokens.token(subject, legacy.email());

        assertThat(api.linkGoogle(legacy.accessToken(), token)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(api.linkGoogle(legacy.accessToken(), token)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(api.linkGoogle(other.accessToken(), token))
                .as("a Google account already linked elsewhere")
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(api.linkGoogle(legacy.accessToken(), newGoogleAccount()))
                .as("an account already linked to another Google account")
                .hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void linkingNeedsASignedInUserAndAValidToken() {
        TestUser legacy = api.registerLegacyUser();

        assertThat(api.linkGoogle(null, newGoogleAccount())).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.get("/api/v1/auth/google/link", null)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.linkGoogle(legacy.accessToken(), "not-a-google-id-token"))
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.login(legacy.email(), TestApi.PASSWORD)).hasStatusOk();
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

    // Email and password, for accounts not yet linked.

    @Test
    void passwordsAreStoredAsArgon2idHashes() {
        TestUser user = api.registerLegacyUser();

        String hash = ownerJdbc()
                .queryForObject("select password_hash from app.app_user where id = ?", String.class, user.id());

        assertThat(hash).startsWith("$argon2id$").doesNotContain(TestApi.PASSWORD);
    }

    @Test
    void signingInWithTheRightPasswordIssuesTokens() {
        TestUser user = api.registerLegacyUser();

        MvcTestResult result = api.login(user.email().toUpperCase(), TestApi.PASSWORD);

        assertThat(result).hasStatusOk();
        assertThat(api.get("/api/v1/me", api.body(result).get("accessToken").stringValue()))
                .hasStatusOk();
    }

    @Test
    void wrongPasswordsAndUnknownEmailsGetTheSameAnswer() {
        TestUser user = api.registerLegacyUser();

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
        TestUser user = api.registerLegacyUser();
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
        swappedMinutesAgo(user, 3);

        MvcTestResult reuse = api.refresh(user.refreshToken());

        assertThat(reuse).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.refresh(rotated.get("refreshToken").stringValue())).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.get("/api/v1/me", rotated.get("accessToken").stringValue()))
                .hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.get("/api/v1/me", user.accessToken())).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(auditActions(user.id())).contains("AUTH_REFRESH_TOKEN_REUSED");
    }

    /** A lost response, or the app and its background sync renewing at once, isn't theft. */
    @Test
    void aRetryJustAfterTheSwapKeepsTheSession() {
        TestUser user = api.registerUser();
        JsonNode first = api.body(api.refresh(user.refreshToken()));

        MvcTestResult retry = api.refresh(user.refreshToken());

        assertThat(retry).hasStatusOk();
        JsonNode second = api.body(retry);
        assertThat(api.get("/api/v1/me", second.get("accessToken").stringValue()))
                .hasStatusOk();
        assertThat(api.refresh(second.get("refreshToken").stringValue())).hasStatusOk();
        assertThat(api.get("/api/v1/me", first.get("accessToken").stringValue()))
                .hasStatusOk();
        assertThat(auditActions(user.id())).doesNotContain("AUTH_REFRESH_TOKEN_REUSED");
    }

    @Test
    void aRetryNeverRevivesASignedOutSession() {
        TestUser user = api.registerUser();
        api.refresh(user.refreshToken());
        api.logout(user.refreshToken());

        assertThat(api.refresh(user.refreshToken())).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void sessionsLastAYearSinceTheLastRenewal() {
        TestUser user = api.registerUser();

        assertThat(api.body(api.refresh(user.refreshToken()))
                        .get("refreshTokenExpiresIn")
                        .longValue())
                .isEqualTo(Duration.ofDays(365).toSeconds());
    }

    @Test
    void reuseOnlyRevokesThatSession() {
        TestUser user = api.registerUser();
        JsonNode otherSession = api.body(api.signInWithGoogle(TestApi.googleToken(user), null));
        api.refresh(user.refreshToken());
        swappedMinutesAgo(user, 3);

        assertThat(api.refresh(user.refreshToken())).hasStatus(HttpStatus.UNAUTHORIZED);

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
        JsonNode otherSession = api.body(api.signInWithGoogle(TestApi.googleToken(user), null));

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
        api.signInWithGoogle(TestApi.googleToken(user), null);

        assertThat(auditActions(user.id())).contains("AUTH_REGISTERED", "AUTH_LOGGED_IN");
    }

    /** Backdates the swap of the user's first refresh token, past the grace for retries. */
    private static void swappedMinutesAgo(TestUser user, int minutes) {
        ownerJdbc()
                .update(
                        "update app.refresh_token set revoked_at = now() - make_interval(mins => ?)"
                                + " where user_id = ? and token_hash = sha256(convert_to(?, 'UTF8'))",
                        minutes,
                        user.id(),
                        user.refreshToken());
    }

    private static String newGoogleAccount() {
        return FakeGoogleIdTokens.token(TestApi.newGoogleSubject(), TestApi.uniqueEmail());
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
