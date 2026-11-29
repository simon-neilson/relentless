package app.relentless.privacy;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/**
 * Through the API, one user never sees another's data (SPEC §9.3). Endpoints take the user from the
 * access token only, so there is no id to swap; these check that nothing leaks between users.
 */
class CrossUserAccessIntegrationTest extends IntegrationTest {

    @Test
    void usersOnlyEverSeeTheirOwnData() {
        TestUser alice = api.registerUser();
        TestUser bob = api.registerUser();
        api.patch("/api/v1/me", bob.accessToken(), Map.of("preferredName", "Bob", "heightCm", 180.5));
        api.patch("/api/v1/settings", bob.accessToken(), Map.of("day.cutoffHour", 5));
        api.post(
                "/api/v1/me/consents",
                bob.accessToken(),
                Map.of("decisions", List.of(Map.of("kind", "HEALTH_DATA", "action", "GRANT", "version", 1))));

        JsonNode profile = api.body(api.get("/api/v1/me", alice.accessToken()));
        assertThat(profile.get("id").stringValue()).isEqualTo(alice.id().toString());
        assertThat(profile.get("preferredName").isNull()).isTrue();

        JsonNode settings = api.body(api.get("/api/v1/settings", alice.accessToken()));
        assertThat(settings.get("settings").findValues("overridden")).allMatch(v -> !v.booleanValue());

        JsonNode consents = api.body(api.get("/api/v1/me/consents", alice.accessToken()));
        assertThat(consents.get("consents").findValues("current")).allMatch(v -> !v.booleanValue());

        MvcTestResult export = api.post("/api/v1/me/export", alice.accessToken(), null);
        assertThat(api.text(export))
                .contains(alice.id().toString())
                .doesNotContain(bob.id().toString(), bob.email(), "Bob", "180.5");
    }

    @Test
    void aSessionCannotBeEndedOrRefreshedByAnotherUsersToken() {
        TestUser alice = api.registerUser();
        TestUser bob = api.registerUser();

        api.logout(alice.refreshToken());

        assertThat(api.get("/api/v1/me", bob.accessToken())).hasStatusOk();
        assertThat(api.refresh(bob.refreshToken())).hasStatusOk();
    }
}
