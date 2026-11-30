package app.relentless.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.auth.FakeGoogleIdTokens;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** Logs carry no secrets, account details or health data (NFR-OBS-01, SPEC §9.2). */
@ExtendWith(OutputCaptureExtension.class)
class LogHygieneIntegrationTest extends IntegrationTest {

    @Test
    void aFullSessionLogsNoPersonalDataOrSecrets(CapturedOutput output) {
        String invite = api.newInviteCode();
        String email = TestApi.uniqueEmail();
        String subject = TestApi.newGoogleSubject();
        String idToken = FakeGoogleIdTokens.token(subject, email);
        api.signInWithGoogle("fake-google|not a real token", null);
        TestUser user = TestUser.from(email, subject, api.body(api.signInWithGoogle(idToken, invite)));
        api.signInWithGoogle(idToken, null);
        api.login(email, "a wrong password for the log test");
        api.patch("/api/v1/me", user.accessToken(), Map.of("dob", "1975-06-15", "heightCm", 171.3));
        api.patch("/api/v1/me", user.accessToken(), Map.of("heightCm", 999.9));
        api.post(
                "/api/v1/me/consents",
                user.accessToken(),
                Map.of("decisions", List.of(Map.of("kind", "HEALTH_DATA", "action", "GRANT", "version", 1))));
        api.post("/api/v1/me/export", user.accessToken(), null);
        api.refresh(user.refreshToken());
        // Past the grace for retries, so the second use counts as reuse.
        ownerJdbc()
                .update(
                        "update app.refresh_token set revoked_at = now() - interval '3 minutes' where user_id = ?",
                        user.id());
        api.refresh(user.refreshToken());

        assertThat(output.getAll())
                .contains("Refresh token reused")
                .doesNotContain(
                        email,
                        subject,
                        idToken,
                        "a wrong password for the log test",
                        invite,
                        user.accessToken(),
                        user.refreshToken(),
                        "1975-06-15",
                        "171.3",
                        "999.9");
    }
}
