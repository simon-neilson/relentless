package app.relentless.auth;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.Jwts;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** Sign in with Apple beside Google (FR-IOS-02): accounts, linking, and revoking on deletion. */
class AppleSignInIntegrationTest extends IntegrationTest {

    @Autowired
    private FakeAppleSignIn apple;

    @AfterEach
    void appleIsSetUpAgain() {
        apple.setAvailable(true);
    }

    @Test
    void aNewAppleAccountWithAnInviteGetsAnAccountAndIsSignedIn() {
        String subject = newAppleSubject();
        String email = TestApi.uniqueEmail();

        MvcTestResult result =
                api.signInWithApple(FakeAppleSignIn.token(subject, email), "code-a1", api.newInviteCode());

        assertThat(result).hasStatusOk();
        UUID userId = userId(result);
        assertThat(ownerJdbc()
                        .queryForMap(
                                "select email, google_subject, apple_subject, password_hash from app.app_user where id = ?",
                                userId))
                .containsEntry("email", email)
                .containsEntry("google_subject", null)
                .containsEntry("apple_subject", subject)
                .containsEntry("password_hash", null);
        assertThat(auditActions(userId)).contains("AUTH_REGISTERED");

        MvcTestResult again = api.signInWithApple(FakeAppleSignIn.token(subject, email), null, null);
        assertThat(again).hasStatusOk();
        assertThat(userId(again)).isEqualTo(userId);
    }

    @Test
    void appleAccountsWithoutARelentlessAccountNeedAnInvite() {
        assertThat(api.signInWithApple(newAppleAccount(), null, null)).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void aPrivateRelayAddressCanMakeANewAccount() {
        String relay = "x" + UUID.randomUUID().toString().replace("-", "") + "@privaterelay.appleid.com";

        assertThat(api.signInWithApple(
                        FakeAppleSignIn.token(newAppleSubject(), relay, true, true), null, api.newInviteCode()))
                .hasStatusOk();
    }

    @Test
    void theAppleAccountIdMattersNotTheEmail() {
        TestUser user = api.registerUser();

        MvcTestResult result =
                api.signInWithApple(FakeAppleSignIn.token(newAppleSubject(), user.email(), false, false), null, null);

        assertThat(result).as("an unverified email never links").hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void aFirstAppleSignInWithTheVerifiedEmailLinksTheAccountBesideGoogle() {
        TestUser user = api.registerUser();
        String subject = newAppleSubject();

        MvcTestResult result =
                api.signInWithApple(FakeAppleSignIn.token(subject, user.email().toUpperCase()), "code-b2", null);

        assertThat(result).hasStatusOk();
        assertThat(userId(result)).isEqualTo(user.id());
        assertThat(api.body(api.get("/api/v1/auth/apple/link", user.accessToken()))
                        .get("linked")
                        .booleanValue())
                .isTrue();
        assertThat(api.signInWithGoogle(TestApi.googleToken(user), null))
                .as("Google still works")
                .hasStatusOk();
        assertThat(auditActions(user.id())).contains("AUTH_APPLE_LINKED");
    }

    @Test
    void aPrivateRelayAddressNeverLinksByEmail() {
        TestUser user = api.registerUser();

        MvcTestResult result =
                api.signInWithApple(FakeAppleSignIn.token(newAppleSubject(), user.email(), true, true), null, null);

        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void aSignedInUserLinksAnAppleAccountFromSettings() {
        TestUser user = api.registerUser();
        String subject = newAppleSubject();
        String relay = FakeAppleSignIn.token(subject, "abc@privaterelay.appleid.com", true, true);

        assertThat(api.linkApple(user.accessToken(), relay, "code-c3")).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(api.linkApple(user.accessToken(), relay, null))
                .as("safe to repeat")
                .hasStatus(HttpStatus.NO_CONTENT);

        MvcTestResult signIn = api.signInWithApple(relay, null, null);
        assertThat(signIn).hasStatusOk();
        assertThat(userId(signIn)).isEqualTo(user.id());
    }

    @Test
    void linkingNeverMovesAnAppleAccount() {
        TestUser user = api.registerUser();
        TestUser other = api.registerUser();
        String token = newAppleAccount();
        assertThat(api.linkApple(user.accessToken(), token, null)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(api.linkApple(other.accessToken(), token, null))
                .as("an Apple account already linked elsewhere")
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(api.linkApple(user.accessToken(), newAppleAccount(), null))
                .as("an account already linked to another Apple account")
                .hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void linkingNeedsASignedInUserAndAValidToken() {
        TestUser user = api.registerUser();

        assertThat(api.linkApple(null, newAppleAccount(), null)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.get("/api/v1/auth/apple/link", null)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.linkApple(user.accessToken(), "not-an-apple-token", null))
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void aTokenForAnotherNonceIsRefused() {
        Map<String, Object> body = new HashMap<>();
        body.put("identityToken", newAppleAccount());
        body.put("nonce", "a-different-nonce");
        body.put("timezone", TestApi.TIMEZONE);
        body.put("inviteCode", api.newInviteCode());

        assertThat(api.post("/api/v1/auth/apple", null, body)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void withoutTheKeyAppleSignInIsUnavailable() {
        apple.setAvailable(false);

        assertThat(api.signInWithApple(newAppleAccount(), null, api.newInviteCode()))
                .hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void appleRefreshTokensAreKeptSealedNotInPlainText() {
        MvcTestResult result = api.signInWithApple(newAppleAccount(), "code-plain-check", api.newInviteCode());

        byte[] stored = ownerJdbc()
                .queryForObject(
                        "select apple_refresh_token from app.app_user where id = ?", byte[].class, userId(result));
        assertThat(stored).isNotEmpty();
        assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain("refresh-plain-check");
    }

    @Test
    void deletingAnAppleAccountConfirmsWithAppleAndRevokesItsTokens() {
        String subject = newAppleSubject();
        String token = FakeAppleSignIn.token(subject, TestApi.uniqueEmail());
        MvcTestResult signIn = api.signInWithApple(token, "code-" + subject, api.newInviteCode());
        String accessToken = api.body(signIn).get("accessToken").stringValue();

        assertThat(api.delete(
                        "/api/v1/me",
                        accessToken,
                        Map.of("appleIdentityToken", newAppleAccount(), "appleNonce", FakeAppleSignIn.NONCE)))
                .as("another Apple account")
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(api.delete("/api/v1/me", accessToken, Map.of("appleIdentityToken", token, "appleNonce", "wrong")))
                .as("the wrong nonce")
                .hasStatus(HttpStatus.FORBIDDEN);

        assertThat(api.delete(
                        "/api/v1/me",
                        accessToken,
                        Map.of("appleIdentityToken", token, "appleNonce", FakeAppleSignIn.NONCE)))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(apple.revoked()).contains("refresh-" + subject);
        assertThat(api.signInWithApple(token, null, null)).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void anAccountWithBothConfirmsDeletionWithEither() {
        TestUser user = api.registerUser();
        String token = newAppleAccount();
        api.linkApple(user.accessToken(), token, null);

        assertThat(api.delete("/api/v1/me", user.accessToken(), Map.of("googleIdToken", TestApi.googleToken(user))))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    private static String newAppleSubject() {
        return "apple-" + UUID.randomUUID();
    }

    private static String newAppleAccount() {
        return FakeAppleSignIn.token(newAppleSubject(), TestApi.uniqueEmail());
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
