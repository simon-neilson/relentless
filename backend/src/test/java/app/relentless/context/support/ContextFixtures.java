package app.relentless.context.support;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** Finding and writing a user's context sections through the API, for the "Your coach" tests. */
public final class ContextFixtures {

    public static final String SECTIONS = "/api/v1/context/sections";

    private ContextFixtures() {}

    /** The user's section of a default type, such as {@code nutrition}. */
    public static JsonNode section(TestApi api, TestUser user, String type) {
        for (JsonNode section : api.body(api.get(SECTIONS, user.accessToken())).get("sections")) {
            if (section.get("type").stringValue().equals(type)) {
                return section;
            }
        }
        throw new AssertionError("No section of type " + type);
    }

    public static UUID sectionId(TestApi api, TestUser user, String type) {
        return UUID.fromString(section(api, user, type).get("id").stringValue());
    }

    /** Writes a section's text and makes it active, with optional dates. */
    public static JsonNode write(TestApi api, TestUser user, String type, String body, String from, String to) {
        JsonNode section = section(api, user, type);
        Map<String, Object> change = new HashMap<>();
        change.put("expectedVersion", section.get("version").intValue());
        change.put("bodyMd", body);
        change.put("status", "ACTIVE");
        if (from != null || to != null) {
            Map<String, Object> validity = new HashMap<>();
            validity.put("from", from);
            validity.put("to", to);
            change.put("validity", validity);
        }
        var result = api.patch(SECTIONS + "/" + section.get("id").stringValue(), user.accessToken(), change);
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    public static JsonNode write(TestApi api, TestUser user, String type, String body) {
        return write(api, user, type, body, null, null);
    }
}
