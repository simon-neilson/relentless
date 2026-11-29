package app.relentless.coach.support;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Helpers for the coach's integration tests. */
public final class CoachTesting {

    private CoachTesting() {}

    /** A Server-Sent Event the coach streamed. */
    public record Event(String name, JsonNode data) {}

    /** A new user who has given all four consents, AI processing included. */
    public static TestUser consentedUser(TestApi api) {
        TestUser user = api.registerUser();
        List<Map<String, Object>> decisions = List.of("TERMS", "PRIVACY", "HEALTH_DATA", "AI_PROCESSING").stream()
                .map(kind -> Map.<String, Object>of("kind", kind, "action", "GRANT", "version", 1))
                .toList();
        assertThat(api.post("/api/v1/me/consents", user.accessToken(), Map.of("decisions", decisions)))
                .hasStatusOk();
        return user;
    }

    /** Writes a default section's text and makes it active. */
    public static void activeSection(TestApi api, TestUser user, String type, String body) {
        JsonNode section = section(api, user, type);
        Map<String, Object> change = new LinkedHashMap<>();
        change.put("expectedVersion", section.get("version").intValue());
        change.put("bodyMd", body);
        change.put("status", "ACTIVE");
        assertThat(api.patch("/api/v1/context/sections/" + section.get("id").stringValue(), user.accessToken(), change))
                .hasStatusOk();
    }

    public static JsonNode section(TestApi api, TestUser user, String type) {
        for (JsonNode section : api.body(api.get("/api/v1/context/sections", user.accessToken()))
                .get("sections")) {
            if (section.get("type").stringValue().equals(type)) {
                return section;
            }
        }
        throw new AssertionError("No section of type " + type);
    }

    /** The events in a streamed response, in order. */
    public static List<Event> events(TestApi api, JsonMapper json, MvcTestResult result) {
        List<Event> events = new ArrayList<>();
        String name = null;
        StringBuilder data = new StringBuilder();
        for (String line : api.text(result).split("\n", -1)) {
            if (line.startsWith("event:")) {
                name = line.substring("event:".length()).strip();
            } else if (line.startsWith("data:")) {
                data.append(line.substring("data:".length()));
            } else if (line.isEmpty() && name != null) {
                events.add(new Event(name, json.readTree(data.toString())));
                name = null;
                data.setLength(0);
            }
        }
        return events;
    }

    /** The text events joined, after the last reset, as the app would show it. */
    public static String streamedText(List<Event> events) {
        StringBuilder text = new StringBuilder();
        for (Event event : events) {
            if (event.name().equals("reset")) {
                text.setLength(0);
            } else if (event.name().equals("text")) {
                text.append(event.data().get("delta").stringValue());
            }
        }
        return text.toString();
    }

    public static Event last(List<Event> events) {
        assertThat(events).isNotEmpty();
        return events.getLast();
    }
}
