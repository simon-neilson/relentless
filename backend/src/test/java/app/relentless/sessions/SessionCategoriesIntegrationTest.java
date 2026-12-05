package app.relentless.sessions;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** Each person's own session categories and types, end to end (FR-TRN-39). Made-up names. */
class SessionCategoriesIntegrationTest extends IntegrationTest {

    // Well in the past, so the days have closed on their own.
    private static final LocalDate D1 = LocalDate.of(2026, 3, 2);

    @Test
    void theStartersAreCopiedOnceEvenWhenAskedForTwiceAtOnce() {
        TestUser user = Consents.consentedUser(api);

        CompletableFuture<?> a =
                CompletableFuture.runAsync(() -> api.get("/api/v1/session-categories", user.accessToken()));
        CompletableFuture<?> b =
                CompletableFuture.runAsync(() -> api.get("/api/v1/session-categories", user.accessToken()));
        CompletableFuture.allOf(a, b).join();

        SessionCatalog starter = SessionCatalog.starter();
        // Everyone's starters: those that wait for a part of the app arrive when it's turned on.
        SessionRegistry everyone = SessionRegistry.of(starter);
        assertThat(rows("session_category", user.id()))
                .isEqualTo(everyone.categories().size());
        assertThat(rows("session_type", user.id())).isEqualTo(everyone.types().size());
        JsonNode list = api.body(api.get("/api/v1/session-categories", user.accessToken()));
        assertThat(list.get("categories")).hasSize(everyone.categories().size());
        assertThat(list.get("categories").get(0).get("id").isNull()).isFalse();
        assertThat(list.get("attendanceMetric").stringValue()).isEqualTo(starter.attendance());
    }

    @Test
    void aCategoryAndTypeAddedAtRuntimeAreCountedWithNoCodeChange() {
        TestUser user = Consents.consentedUser(api);
        TestUser other = Consents.consentedUser(api);
        api.get("/api/v1/session-categories", user.accessToken());
        UUID category = UUID.randomUUID();
        ownerJdbc().update("""
                insert into app.session_category (id, user_id, key, name, burns_energy, exercise)
                values (?, ?, 'glimmering', decode('00', 'hex') || convert_to('Glimmering', 'UTF8'), false, false)
                """, category, user.id());
        ownerJdbc().update("""
                insert into app.session_type (id, user_id, category_id, key, name, aliases)
                values (?, ?, ?, 'twinkle', decode('00', 'hex') || convert_to('Twinkle', 'UTF8'),
                        decode('00', 'hex') || convert_to('["twinkling"]', 'UTF8'))
                """, UUID.randomUUID(), user.id(), category);
        assertThat(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "ACTIVITY",
                                        "occurredOn",
                                        D1.toString(),
                                        "description",
                                        "Twinkling",
                                        "activity",
                                        Map.of("type", "twinkling", "durationMin", 25))))))
                .hasStatus(HttpStatus.CREATED);

        String window = "&window=range:" + D1 + ".." + D1 + "&aggregation=sum";
        assertThat(stat(user, "sessions.glimmering.twinkle.count" + window)).isEqualTo(1);
        assertThat(stat(user, "sessions.glimmering.twinkle.minutes" + window)).isEqualTo(25);
        assertThat(stat(user, "sessions.glimmering.twinkle.days" + window)).isEqualTo(1);
        assertThat(stat(user, "sessions.glimmering.count" + window)).isEqualTo(1);
        // Not exercise, so not active minutes, and not a workout.
        assertThat(stat(user, "activity.activeMinutes" + window)).isZero();
        assertThat(stat(user, "workouts.count" + window)).isZero();

        JsonNode list = api.body(api.get("/api/v1/session-categories", user.accessToken()));
        List<String> metrics = new ArrayList<>();
        for (JsonNode c : list.get("categories")) {
            for (JsonNode t : c.get("types")) {
                t.get("metrics").forEach(m -> metrics.add(m.get("metric").stringValue()));
            }
        }
        assertThat(metrics).contains("sessions.glimmering.twinkle.days");

        // Someone else has no such category, and asking for it lists theirs.
        assertThat(api.get("/api/v1/stats?metric=sessions.glimmering.count" + window, other.accessToken()))
                .hasStatus(HttpStatus.BAD_REQUEST)
                .bodyText()
                .contains("sessions.workout.count");
    }

    @Test
    void theExportHasThePersonsCategoriesAndTypes() {
        TestUser user = Consents.consentedUser(api);
        api.get("/api/v1/session-categories", user.accessToken());

        JsonNode export = api.body(api.post("/api/v1/me/export", user.accessToken(), null));

        assertThat(export.get("sections").get("sessionCategories").get("categories"))
                .hasSize(SessionRegistry.of(SessionCatalog.starter())
                        .categories()
                        .size());
    }

    private double stat(TestUser user, String query) {
        JsonNode value = api.body(api.get("/api/v1/stats?metric=" + query, user.accessToken()))
                .get("value");
        return value.isNull() ? 0 : value.doubleValue();
    }

    private static int rows(String table, UUID userId) {
        return ownerJdbc()
                .queryForObject("select count(*) from app." + table + " where user_id = ?", Integer.class, userId);
    }
}
