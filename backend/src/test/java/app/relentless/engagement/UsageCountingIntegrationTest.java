package app.relentless.engagement;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/** Use is counted per day, function and client, and nothing else is kept (FR-ADM-05, D47). */
class UsageCountingIntegrationTest extends IntegrationTest {

    @Test
    void eachSignedInRequestThatWorksIsCountedAgainstItsFunctionAndClient() {
        TestUser user = api.registerUser();

        get("/api/v1/goals?date=2026-12-01", user, "web/1.2.3");
        get("/api/v1/goals?date=2026-12-01", user, "web/1.2.3");
        get("/api/v1/goals?date=2026-12-01", user, "android/0.1.0+7");
        get("/api/v1/settings", user, null);
        // A request that fails isn't use.
        assertThat(mvc.get()
                        .uri("/api/v1/blocks/not-a-block")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken())
                        .exchange())
                .hasStatus4xxClientError();

        List<Map<String, Object>> rows = ownerJdbc()
                .queryForList(
                        "select function, client, active, requests from app.usage_day where user_id = ?"
                                + " order by function, client",
                        user.id());
        assertThat(rows)
                .containsExactly(
                        Map.of("function", "goals", "client", "android", "active", true, "requests", 1),
                        Map.of("function", "goals", "client", "web", "active", true, "requests", 2),
                        Map.of("function", "settings", "client", "other", "active", true, "requests", 1));
    }

    @Test
    void aBackgroundSyncIsCountedButDoesntMakeTheDayActive() {
        TestUser user = api.registerUser();

        get("/api/v1/sync/status", user, "android/0.1.0+7");

        assertThat(ownerJdbc().queryForList("select function, active from app.usage_day where user_id = ?", user.id()))
                .containsExactly(Map.of("function", "device_data", "active", false));
    }

    @Test
    void aPersonsCountsGoWithTheirAccount() {
        TestUser user = api.registerUser();
        get("/api/v1/goals?date=2026-12-01", user, "web/1");

        assertThat(ownerJdbc()
                        .queryForObject("select count(*) from app.usage_day where user_id = ?", Long.class, user.id()))
                .isEqualTo(1);
        ownerJdbc().update("delete from app.app_user where id = ?", user.id());
        assertThat(ownerJdbc()
                        .queryForObject("select count(*) from app.usage_day where user_id = ?", Long.class, user.id()))
                .isZero();
    }

    private void get(String path, TestUser user, String client) {
        var request = mvc.get().uri(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken());
        if (client != null) {
            request.header("X-Relentless-Client", client);
        }
        assertThat(request.exchange()).hasStatus(HttpStatus.OK);
    }
}
