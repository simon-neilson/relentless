package app.relentless.sources;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Connecting sources (FR-SRC-01, FR-SRC-02): a connection names which of the person's own types each
 * label becomes, by id, so a renamed type and one added today both work. Made-up names.
 */
class SourcesIntegrationTest extends IntegrationTest {

    private static final String SOURCES = "/api/v1/sources";

    @Autowired
    private SourceRegistry registry;

    @Test
    void everySourceIsListedWithWhatItReadsAndNothingIsConnected() {
        TestUser user = Consents.consentedUser(api);
        JsonNode list = api.body(api.get(SOURCES, user.accessToken())).get("sources");
        assertThat(list).hasSize(registry.all().size());
        for (JsonNode source : list) {
            assertThat(source.get("reads").stringValue()).isNotBlank();
            assertThat(source.get("why").stringValue()).isNotBlank();
            assertThat(source.get("connection").isNull()).isTrue();
        }
    }

    @Test
    void aMappingFollowsATypeThatIsRenamedOrAddedToday() {
        TestUser user = Consents.consentedUser(api);
        String key = mappedSource();
        UUID typeId = addType(user, "Glimmerwork", "Shimmer drills");

        JsonNode list = connect(user, key, List.of(item("app.example.one", "Example one", typeId)));
        JsonNode connection = source(list, key).get("connection");
        assertThat(connection.get("status").stringValue()).isEqualTo("CONNECTED");
        assertThat(connection.get("mapping").get(0).get("sessionTypeId").stringValue())
                .isEqualTo(typeId.toString());

        // Renamed: the mapping holds the id, so it still lands on the same type.
        assertThat(api.patch(
                        "/api/v1/session-categories/types/" + typeId,
                        user.accessToken(),
                        Map.of("name", "Sparkle drills")))
                .hasStatusOk();
        connection = source(api.body(api.get(SOURCES, user.accessToken())), key).get("connection");
        assertThat(connection.get("mapping").get(0).get("sessionTypeId").stringValue())
                .isEqualTo(typeId.toString());

        // Changing the mapping replaces it; a label left out is never read.
        UUID other = addType(user, "Lanternry", "Wick trimming");
        list = connect(user, key, List.of(item("app.example.two", "Example two", other)));
        assertThat(source(list, key).get("connection").get("mapping")).hasSize(1);
        assertThat(source(list, key)
                        .get("connection")
                        .get("mapping")
                        .get(0)
                        .get("label")
                        .stringValue())
                .isEqualTo("app.example.two");
    }

    @Test
    void aMappingMustNameYourOwnLiveTypes() {
        TestUser user = Consents.consentedUser(api);
        TestUser someoneElse = Consents.consentedUser(api);
        String key = mappedSource();
        UUID theirs = addType(someoneElse, "Glimmerwork", "Shimmer drills");

        assertThat(api.put(
                        SOURCES + "/" + key + "/connection",
                        user.accessToken(),
                        Map.of("mapping", List.of(item("app.example.one", "Example one", theirs)))))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.put(
                        SOURCES + "/" + key + "/connection",
                        user.accessToken(),
                        Map.of("mapping", List.of(item("app.example.one", "Example one", UUID.randomUUID())))))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.put(SOURCES + "/no_such_source/connection", user.accessToken(), Map.of("mapping", List.of())))
                .hasStatus(HttpStatus.NOT_FOUND);
        String unmapped = registry.all().stream()
                .filter(s -> !s.route().mapped())
                .findFirst()
                .orElseThrow()
                .key();
        assertThat(api.put(SOURCES + "/" + unmapped + "/connection", user.accessToken(), Map.of("mapping", List.of())))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void disconnectingForgetsTheConnectionAndAnExportCarriesItWithoutAToken() {
        TestUser user = Consents.consentedUser(api);
        String key = mappedSource();
        UUID typeId = addType(user, "Glimmerwork", "Shimmer drills");
        connect(user, key, List.of(item("app.example.one", "Example one", typeId)));

        JsonNode export = api.body(api.post("/api/v1/me/export", user.accessToken(), null));
        JsonNode connections = export.get("sections").get("sourceConnections");
        assertThat(connections).hasSize(1);
        assertThat(connections.get(0).get("source").stringValue()).isEqualTo(key);
        assertThat(connections.toString()).doesNotContain("token");

        var result = api.delete(SOURCES + "/" + key + "/connection?deleteData=true", user.accessToken(), Map.of());
        assertThat(result).hasStatusOk();
        assertThat(api.body(result).get("deleted").booleanValue()).isTrue();
        assertThat(source(api.body(api.get(SOURCES, user.accessToken())), key)
                        .get("connection")
                        .isNull())
                .isTrue();
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.audit_event where user_id = ? and action = 'SOURCE_DATA_DELETED'",
                                Integer.class,
                                user.id()))
                .isEqualTo(1);
    }

    @Test
    void thePhonesRecordsBecomeSessionsOfTheMappedTypeWithMinutesOnlyAndNeverTwice() {
        TestUser user = Consents.consentedUser(api);
        String key = phoneSource();
        // Even mapped to a type that counts as exercise, the phone's time adds no burn and no active
        // minutes: it recorded an app open, not movement.
        UUID typeId = addType(user, "Shimmering", "Glint", true);
        String glint = metricOf(user, typeId);
        connect(user, key, List.of(item("app.example.one", "Example one", typeId)));

        Map<String, Object> first = record("r1", "app.example.one", "2026-03-02T02:00:00Z", "2026-03-02T02:25:00Z");
        Map<String, Object> second = record("r2", "app.example.one", "2026-03-02T05:00:00Z", "2026-03-02T05:10:00Z");
        Map<String, Object> unmapped = record("r3", "app.example.two", "2026-03-02T06:00:00Z", "2026-03-02T07:00:00Z");
        JsonNode result = send(user, key, List.of(first, second, unmapped));
        assertThat(result.get("created").intValue()).isEqualTo(2);
        assertThat(result.get("skipped").intValue()).isEqualTo(1);

        // Sent again: nothing changes. One that grew is updated, not added.
        result = send(user, key, List.of(first, second));
        assertThat(result.get("unchanged").intValue()).isEqualTo(2);
        result = send(
                user, key, List.of(record("r2", "app.example.one", "2026-03-02T05:00:00Z", "2026-03-02T05:20:00Z")));
        assertThat(result.get("updated").intValue()).isEqualTo(1);

        assertThat(stat(user, glint + ".count")).isEqualTo(2);
        assertThat(stat(user, glint + ".minutes")).isEqualTo(45);
        assertThat(stat(user, "activity.activeMinutes")).isZero();
        assertThat(stat(user, "activity.activeKcal")).isZero();
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.activity_entry where user_id = ? and source = 'SOURCE'"
                                        + " and active_kcal is null and steps is null and deleted_at is null",
                                Integer.class,
                                user.id()))
                .isEqualTo(2);
        JsonNode sources = api.body(api.get(SOURCES, user.accessToken()));
        assertThat(source(sources, key).get("connection").get("lastSyncedAt").isNull())
                .isFalse();

        // Disconnecting with delete takes what it brought in with it.
        assertThat(api.delete(SOURCES + "/" + key + "/connection?deleteData=true", user.accessToken(), Map.of()))
                .hasStatusOk();
        assertThat(stat(user, glint + ".count")).isZero();
        assertThat(api.post(SOURCES + "/" + key + "/records", user.accessToken(), Map.of("records", List.of(first))))
                .hasStatus(HttpStatus.CONFLICT);
    }

    private String phoneSource() {
        return registry.all().stream()
                .filter(s -> s.route() == SourceRegistry.Route.PHONE_RECORD)
                .findFirst()
                .orElseThrow()
                .key();
    }

    private static Map<String, Object> record(String id, String label, String start, String end) {
        return Map.of("externalId", id, "label", label, "startAt", start, "endAt", end);
    }

    private JsonNode send(TestUser user, String key, List<Map<String, Object>> records) {
        var result = api.post(SOURCES + "/" + key + "/records", user.accessToken(), Map.of("records", records));
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private double stat(TestUser user, String metric) {
        JsonNode value = api.body(api.get(
                        "/api/v1/stats?metric=" + metric + "&window=range:2026-03-02..2026-03-02&aggregation=sum",
                        user.accessToken()))
                .get("value");
        return value.isNull() ? 0 : value.doubleValue();
    }

    private String mappedSource() {
        return registry.all().stream()
                .filter(s -> s.route().mapped())
                .findFirst()
                .orElseThrow()
                .key();
    }

    /** The start of a type's metrics' names: its category's key and its own, which are random. */
    private String metricOf(TestUser user, UUID typeId) {
        for (JsonNode c : api.body(api.get("/api/v1/session-categories", user.accessToken()))
                .get("categories")) {
            for (JsonNode t : c.get("types")) {
                if (t.get("id").stringValue().equals(typeId.toString())) {
                    return "sessions." + c.get("key").stringValue() + "."
                            + t.get("key").stringValue();
                }
            }
        }
        throw new AssertionError("No type " + typeId);
    }

    private UUID addType(TestUser user, String category, String type) {
        return addType(user, category, type, false);
    }

    private UUID addType(TestUser user, String category, String type, boolean exercise) {
        JsonNode all = api.body(api.post(
                "/api/v1/session-categories",
                user.accessToken(),
                Map.of("name", category, "burnsEnergy", exercise, "exercise", exercise)));
        String categoryId = null;
        for (JsonNode c : all.get("categories")) {
            if (c.get("name").stringValue().equals(category)) {
                categoryId = c.get("id").stringValue();
            }
        }
        all = api.body(api.post(
                "/api/v1/session-categories/" + categoryId + "/types", user.accessToken(), Map.of("name", type)));
        for (JsonNode c : all.get("categories")) {
            for (JsonNode t : c.get("types")) {
                if (t.get("name").stringValue().equals(type)) {
                    return UUID.fromString(t.get("id").stringValue());
                }
            }
        }
        throw new AssertionError("No type " + type);
    }

    private JsonNode connect(TestUser user, String key, List<Map<String, Object>> mapping) {
        var result = api.put(SOURCES + "/" + key + "/connection", user.accessToken(), Map.of("mapping", mapping));
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private static Map<String, Object> item(String label, String name, UUID typeId) {
        return Map.of("label", label, "name", name, "sessionTypeId", typeId.toString());
    }

    private static JsonNode source(JsonNode list, String key) {
        for (JsonNode s : list.get("sources")) {
            if (s.get("key").stringValue().equals(key)) {
                return s;
            }
        }
        throw new AssertionError("No source " + key);
    }
}
