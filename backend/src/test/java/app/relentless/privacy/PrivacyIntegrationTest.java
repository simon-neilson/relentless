package app.relentless.privacy;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.auth.FakeGoogleIdTokens;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** Export (FR-DATA-01) and account deletion (FR-DATA-03). */
class PrivacyIntegrationTest extends IntegrationTest {

    @Test
    void exportContainsEverySectionOfTheUsersData() {
        TestUser user = api.registerUser();
        api.patch("/api/v1/me", user.accessToken(), Map.of("preferredName", "Sam"));
        api.patch("/api/v1/settings", user.accessToken(), Map.of("undo.seconds", 20));
        api.post(
                "/api/v1/me/consents",
                user.accessToken(),
                Map.of("decisions", List.of(Map.of("kind", "TERMS", "action", "GRANT", "version", 1))));

        MvcTestResult result = api.post("/api/v1/me/export", user.accessToken(), null);

        assertThat(result).hasStatusOk();
        assertThat(result.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
                .startsWith("attachment; filename=\"relentless-export-");
        JsonNode export = api.body(result);
        assertThat(export.get("formatVersion").intValue()).isEqualTo(1);
        JsonNode sections = export.get("sections");
        assertThat(sections.propertyNames())
                .containsExactly(
                        "profile",
                        "consents",
                        "settings",
                        "context",
                        "coverage",
                        "targets",
                        "interviews",
                        "uploads",
                        "goals",
                        "logging",
                        "bodyPhotos",
                        "reminders",
                        "library",
                        "imports",
                        "history",
                        "calcProfiles",
                        "sessionCategories",
                        "exercises",
                        "trainingBlocks",
                        "trainingSessions",
                        "blockInterviews",
                        "ai",
                        "usageCounts",
                        "ownAi",
                        "deviceData",
                        "sourceConnections",
                        "sessionTotals",
                        "calendarFeeds",
                        "coaching",
                        "contextProposals",
                        "sessionProposals",
                        "money",
                        "problemReports",
                        "auditEvents");
        assertThat(sections.get("profile").get("preferredName").stringValue()).isEqualTo("Sam");
        assertThat(sections.get("consents").get(0).get("kind").stringValue()).isEqualTo("TERMS");
        assertThat(sections.get("settings").get("undo.seconds").intValue()).isEqualTo(20);
        assertThat(sections.get("auditEvents").findValuesAsString("action"))
                .contains("AUTH_REGISTERED", "CONSENT_GRANTED");
        assertThat(api.text(result)).doesNotContain("passwordHash", "argon2");
        assertThat(auditActions(user.id())).contains("EXPORT_CREATED");
    }

    @Test
    void deletionNeedsAFreshSignInWithTheLinkedGoogleAccount() {
        TestUser user = api.registerUser();
        String someoneElse = FakeGoogleIdTokens.token(TestApi.newGoogleSubject(), user.email());

        assertThat(api.delete("/api/v1/me", user.accessToken(), Map.of("googleIdToken", someoneElse)))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(api.delete("/api/v1/me", user.accessToken(), Map.of("googleIdToken", "not a token")))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(api.delete("/api/v1/me", user.accessToken(), Map.of("password", TestApi.PASSWORD)))
                .as("a linked account has no password")
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(api.get("/api/v1/me", user.accessToken())).hasStatusOk();
    }

    @Test
    void anAccountNotYetLinkedConfirmsDeletionWithItsPassword() {
        TestUser user = api.registerLegacyUser();

        assertThat(api.delete("/api/v1/me", user.accessToken(), Map.of("password", "not the password")))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(api.get("/api/v1/me", user.accessToken())).hasStatusOk();
        assertThat(api.delete("/api/v1/me", user.accessToken(), Map.of("password", TestApi.PASSWORD)))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    /** A stolen access token mustn't be a way to guess the password (SPEC §9.3). */
    @Test
    void wrongDeletionPasswordsCountTowardsTheSignInLimit() {
        TestUser user = api.registerLegacyUser();
        for (int i = 0; i < 5; i++) {
            assertThat(api.delete("/api/v1/me", user.accessToken(), Map.of("password", "guess " + i)))
                    .hasStatus(HttpStatus.FORBIDDEN);
        }

        assertThat(api.delete("/api/v1/me", user.accessToken(), Map.of("password", TestApi.PASSWORD)))
                .hasStatus(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(api.login(user.email(), TestApi.PASSWORD)).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(api.get("/api/v1/me", user.accessToken())).hasStatusOk();
    }

    @Test
    void deletionRemovesAllPersonalDataAndEndsEverySession() {
        TestUser user = api.registerUser();
        api.patch("/api/v1/settings", user.accessToken(), Map.of("undo.seconds", 20));
        api.post(
                "/api/v1/me/consents",
                user.accessToken(),
                Map.of("decisions", List.of(Map.of("kind", "HEALTH_DATA", "action", "GRANT", "version", 1))));

        MvcTestResult result =
                api.delete("/api/v1/me", user.accessToken(), Map.of("googleIdToken", TestApi.googleToken(user)));

        assertThat(result).hasStatus(HttpStatus.NO_CONTENT);
        for (String table : List.of("refresh_token", "consent", "setting", "audit_event")) {
            assertThat(ownerJdbc()
                            .queryForObject(
                                    "select count(*) from app." + table + " where user_id = ?",
                                    Integer.class,
                                    user.id()))
                    .as(table)
                    .isZero();
        }
        assertThat(ownerJdbc()
                        .queryForObject("select count(*) from app.app_user where id = ?", Integer.class, user.id()))
                .isZero();
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.audit_event where user_id is null and action = 'ACCOUNT_DELETED'"
                                        + " and resource_id = ?",
                                Integer.class,
                                user.id().toString()))
                .as("the deletion itself is still on record")
                .isEqualTo(1);
        assertThat(api.get("/api/v1/me", user.accessToken())).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.refresh(user.refreshToken())).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.signInWithGoogle(TestApi.googleToken(user), null)).hasStatus(HttpStatus.FORBIDDEN);
    }

    private static List<String> auditActions(UUID userId) {
        return ownerJdbc()
                .queryForList("select action from app.audit_event where user_id = ? order by at", String.class, userId);
    }
}
