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

    private String mappedSource() {
        return registry.all().stream()
                .filter(s -> s.route().mapped())
                .findFirst()
                .orElseThrow()
                .key();
    }

    private UUID addType(TestUser user, String category, String type) {
        JsonNode all = api.body(api.post(
                "/api/v1/session-categories",
                user.accessToken(),
                Map.of("name", category, "burnsEnergy", false, "exercise", false)));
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
