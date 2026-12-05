package app.relentless.appversion;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.Collections;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** The update check and its page in the admin console (SPEC §4.29, FR-ADM-20, D79). */
class AppVersionIntegrationTest extends IntegrationTest {

    private static final long LATEST = 29_412_345L;

    @Autowired
    private PublishedBuilds published;

    private TestUser admin;

    @BeforeEach
    void aPublishedBuildAndAnAdmin() {
        published.remember(Map.of(
                AppPlatform.ANDROID, new PublishedBuilds.Published(LATEST, "0.1.0", "abc1234", null),
                AppPlatform.WEAR, new PublishedBuilds.Published(LATEST, "0.1.0", "abc1234", null)));
        admin = api.registerUser();
        ownerJdbc().queryForObject("select app.grant_admin(?)", String.class, admin.email());
    }

    @AfterEach
    void clearUp() {
        ownerJdbc().update("delete from app.app_minimum_build");
        ownerJdbc().queryForObject("select app.revoke_admin(?)", String.class, admin.email());
        published.remember(Collections.emptyMap());
    }

    @Test
    void anOlderBuildCanUpdateAndTheLatestIsUpToDateWithNoSignIn() {
        JsonNode older = check("/api/v1/app/version?platform=android&build=" + (LATEST - 60));
        assertThat(older.get("app").get("status").stringValue()).isEqualTo("UPDATE_AVAILABLE");
        assertThat(older.get("app").get("latest").get("build").asLong()).isEqualTo(LATEST);
        assertThat(older.get("app").get("downloadUrl").stringValue()).endsWith("/relentless.apk");
        assertThat(older.get("app").get("minimumBuild").isNull()).isTrue();
        assertThat(older.get("watch").isNull()).isTrue();

        JsonNode latest = check("/api/v1/app/version?platform=android&build=" + LATEST + "&watchBuild=" + (LATEST - 1));
        assertThat(latest.get("app").get("status").stringValue()).isEqualTo("UP_TO_DATE");
        assertThat(latest.get("watch").get("status").stringValue()).isEqualTo("UPDATE_AVAILABLE");
        assertThat(latest.get("watch").get("downloadUrl").stringValue()).endsWith("/relentless-watch.apk");
    }

    @Test
    void aMinimumSetInTheConsoleStopsOlderBuildsAtOnceAndClears() {
        JsonNode page = api.body(
                api.put("/api/v1/admin/app-versions/android", admin.accessToken(), Map.of("minimumBuild", LATEST)));
        JsonNode android = page.get("apps").get(0);
        assertThat(android.get("platform").stringValue()).isEqualTo("android");
        assertThat(android.get("setBuild").asLong()).isEqualTo(LATEST);
        assertThat(android.get("minimumBuild").asLong()).isEqualTo(LATEST);
        assertThat(android.get("floorBuild").asLong()).isZero();

        JsonNode stopped = check("/api/v1/app/version?platform=android&build=" + (LATEST - 1));
        assertThat(stopped.get("app").get("status").stringValue()).isEqualTo("UPDATE_NEEDED");
        assertThat(stopped.get("app").get("minimumBuild").asLong()).isEqualTo(LATEST);
        // The watch has a minimum of its own.
        JsonNode watch = check("/api/v1/app/version?platform=android&build=" + LATEST + "&watchBuild=" + (LATEST - 1));
        assertThat(watch.get("watch").get("status").stringValue()).isEqualTo("UPDATE_AVAILABLE");

        java.util.HashMap<String, Object> clear = new java.util.HashMap<>();
        clear.put("minimumBuild", null);
        api.put("/api/v1/admin/app-versions/android", admin.accessToken(), clear);
        JsonNode cleared = check("/api/v1/app/version?platform=android&build=" + (LATEST - 1));
        assertThat(cleared.get("app").get("status").stringValue()).isEqualTo("UPDATE_AVAILABLE");

        Integer audited = ownerJdbc()
                .queryForObject(
                        "select count(*) from app.audit_event where user_id = ? and action = 'ADMIN_CHANGED_APP_MINIMUM'",
                        Integer.class,
                        admin.id());
        assertThat(audited).isEqualTo(2);
    }

    @Test
    void aMinimumNewerThanTheLatestIsRefused() {
        assertThat(api.put(
                        "/api/v1/admin/app-versions/android", admin.accessToken(), Map.of("minimumBuild", LATEST + 1)))
                .hasStatus(409);
    }

    @Test
    void onlyAnAdminSeesOrSetsIt() {
        TestUser member = api.registerUser();
        assertThat(api.get("/api/v1/admin/app-versions", member.accessToken())).hasStatus(404);
        assertThat(api.put("/api/v1/admin/app-versions/android", member.accessToken(), Map.of("minimumBuild", 1)))
                .hasStatus(404);
    }

    @Test
    void anUnknownPlatformIsABadRequest() {
        assertThat(mvc.get().uri("/api/v1/app/version?platform=wear&build=1")).hasStatus(400);
    }

    private JsonNode check(String path) {
        var result = mvc.get().uri(path).exchange();
        assertThat(result).hasStatusOk();
        return api.body(result);
    }
}
