package app.relentless.support;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.TestApi.TestUser;
import java.util.List;
import java.util.Map;

/** Registers users who have given every first-run consent (FR-ACC-03). */
public final class Consents {

    private Consents() {}

    public static TestUser consentedUser(TestApi api) {
        TestUser user = api.registerUser();
        List<Map<String, Object>> decisions = List.of("TERMS", "PRIVACY", "HEALTH_DATA", "AI_PROCESSING").stream()
                .map(kind -> Map.<String, Object>of("kind", kind, "action", "GRANT", "version", 1))
                .toList();
        assertThat(api.post("/api/v1/me/consents", user.accessToken(), Map.of("decisions", decisions)))
                .hasStatusOk();
        return user;
    }
}
