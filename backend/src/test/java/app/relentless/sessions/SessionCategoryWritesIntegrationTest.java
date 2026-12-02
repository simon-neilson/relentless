package app.relentless.sessions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.JsonNode;

/**
 * Your own categories and types (FR-TRN-39): added, renamed and archived in the app, proposed by the
 * coach and saved only on a yes, picked when logging and in Train. Nothing creates a session that
 * wasn't done (FR-TRN-45). Made-up names and figures.
 */
class SessionCategoryWritesIntegrationTest extends IntegrationTest {

    private static final String CATEGORIES = "/api/v1/session-categories";

    @Autowired
    private SessionTools tools;

    @Test
    void aCategoryAndATypeAreAddedRenamedAndArchivedAndKeepTheirKeys() {
        TestUser user = Consents.consentedUser(api);
        JsonNode all = post(
                user,
                CATEGORIES,
                Map.of(
                        "name",
                        "Quillwork",
                        "icon",
                        "pencil",
                        "burnsEnergy",
                        false,
                        "exercise",
                        false,
                        "coachBrief",
                        "Keep it regular; no training advice."));
        JsonNode quill = category(all, "quillwork");
        assertThat(quill.get("name").stringValue()).isEqualTo("Quillwork");
        assertThat(quill.get("burnsEnergy").booleanValue()).isFalse();
        // A second of the same name gets a key of its own.
        assertThat(category(
                        post(user, CATEGORIES, Map.of("name", "Quillwork", "burnsEnergy", false, "exercise", false)),
                        "quillwork_2"))
                .isNotNull();

        String categoryId = quill.get("id").stringValue();
        all = post(
                user,
                CATEGORIES + "/" + categoryId + "/types",
                Map.of(
                        "name",
                        "Ink drills",
                        "aliases",
                        List.of("Inking", "nibwork"),
                        "setRecords",
                        List.of("time"),
                        "totals",
                        List.of(Map.of("name", "Time spent", "unit", "min", "from", "MINUTES", "report", "SUM")),
                        "headlineTotal",
                        "time_spent",
                        "better",
                        "MORE"));
        JsonNode ink = type(category(all, "quillwork"), "ink_drills");
        assertThat(ink.get("aliases").toString()).isEqualTo("[\"inking\",\"nibwork\"]");
        assertThat(ink.get("setRecords").toString()).isEqualTo("[\"time\"]");
        assertThat(ink.get("headlineTotal").stringValue()).isEqualTo("time_spent");
        assertThat(ink.get("burnsEnergy").booleanValue()).isFalse();
        assertThat(ink.get("ownSwitches").booleanValue()).isFalse();
        // Its metrics are named for its keys.
        assertThat(ink.get("metrics").toString()).contains("sessions.quillwork.ink_drills.count");

        // Another type can't take one of its words.
        assertThat(api.post(
                        CATEGORIES + "/" + categoryId + "/types",
                        user.accessToken(),
                        Map.of("name", "Blotting", "aliases", List.of("nibwork"))))
                .hasStatus(HttpStatus.CONFLICT);
        // A headline that isn't one of its totals, or a set that's done and timed, is refused.
        assertThat(api.post(
                        CATEGORIES + "/" + categoryId + "/types",
                        user.accessToken(),
                        Map.of("name", "Blotting", "headlineTotal", "reach")))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(api.post(
                        CATEGORIES + "/" + categoryId + "/types",
                        user.accessToken(),
                        Map.of("name", "Blotting", "setRecords", List.of("done", "time"))))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

        // Renamed, it keeps its key and so its figures; its own switch, then back to its category's.
        String typeId = ink.get("id").stringValue();
        all = patch(user, CATEGORIES + "/types/" + typeId, Map.of("name", "Nib drills", "burnsEnergy", true));
        ink = type(category(all, "quillwork"), "ink_drills");
        assertThat(ink.get("name").stringValue()).isEqualTo("Nib drills");
        assertThat(ink.get("burnsEnergy").booleanValue()).isTrue();
        assertThat(ink.get("ownSwitches").booleanValue()).isTrue();
        all = patch(user, CATEGORIES + "/types/" + typeId, Map.of("followCategory", true));
        assertThat(type(category(all, "quillwork"), "ink_drills")
                        .get("burnsEnergy")
                        .booleanValue())
                .isFalse();

        // Archived, it stays listed with its history, and its word is free for another type.
        all = patch(user, CATEGORIES + "/types/" + typeId, Map.of("archived", true));
        assertThat(type(category(all, "quillwork"), "ink_drills")
                        .get("archived")
                        .booleanValue())
                .isTrue();
        post(user, CATEGORIES + "/" + categoryId + "/types", Map.of("name", "Blotting", "aliases", List.of("nibwork")));

        // An archived category takes no new types until it's brought back.
        patch(user, CATEGORIES + "/" + categoryId, Map.of("archived", true));
        assertThat(api.post(CATEGORIES + "/" + categoryId + "/types", user.accessToken(), Map.of("name", "Scratch")))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        all = patch(user, CATEGORIES + "/" + categoryId, Map.of("archived", false, "name", "Penwork"));
        assertThat(category(all, "quillwork").get("name").stringValue()).isEqualTo("Penwork");

        // Someone else's are out of reach.
        TestUser other = Consents.consentedUser(api);
        assertThat(api.patch(CATEGORIES + "/types/" + typeId, other.accessToken(), Map.of("name", "Mine")))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void promptsAreSetOnACategoryAndATypeFollowsThemUnlessItHasItsOwn() {
        TestUser user = Consents.consentedUser(api);
        JsonNode all = post(
                user,
                CATEGORIES,
                Map.of(
                        "name",
                        "Quillwork",
                        "burnsEnergy",
                        false,
                        "exercise",
                        false,
                        "prompts",
                        List.of(Map.of("text", "  Roll your shoulders.  ", "everyMinutes", 25))));
        JsonNode quill = category(all, "quillwork");
        assertThat(quill.get("prompts").toString())
                .isEqualTo("[{\"text\":\"Roll your shoulders.\",\"everyMinutes\":25}]");
        String categoryId = quill.get("id").stringValue();
        all = post(user, CATEGORIES + "/" + categoryId + "/types", Map.of("name", "Ink drills"));
        JsonNode ink = type(category(all, "quillwork"), "ink_drills");
        assertThat(ink.get("prompts").toString()).isEqualTo(quill.get("prompts").toString());

        String typeId = ink.get("id").stringValue();
        all = patch(user, CATEGORIES + "/types/" + typeId, Map.of("prompts", List.of()));
        assertThat(type(category(all, "quillwork"), "ink_drills").get("prompts").toString())
                .isEqualTo("[]");
        all = patch(user, CATEGORIES + "/types/" + typeId, Map.of("followCategory", true));
        assertThat(type(category(all, "quillwork"), "ink_drills").get("prompts").size())
                .isEqualTo(1);

        all = patch(
                user,
                CATEGORIES + "/" + categoryId,
                Map.of("prompts", List.of(Map.of("text", "Look away for a moment.", "everyMinutes", 20))));
        assertThat(type(category(all, "quillwork"), "ink_drills")
                        .get("prompts")
                        .get(0)
                        .get("everyMinutes")
                        .intValue())
                .isEqualTo(20);
        assertThat(api.patch(
                        CATEGORIES + "/" + categoryId,
                        user.accessToken(),
                        Map.of("prompts", List.of(Map.of("text", "Too often", "everyMinutes", 1)))))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aProposedTypeSavesNothingUntilAcceptedAndThenLogsTheSessionTheySaidTheyDid() {
        TestUser user = Consents.consentedUser(api);
        LocalDate day = LocalDate.now().minusDays(1);
        api.get(CATEGORIES, user.accessToken());
        int types = typeCount(user);
        JsonNode input = json.readTree("""
                {"categoryKey": null,
                 "newCategory": {"name": "Lanternwork", "icon": null, "description": null,
                                 "burnsEnergy": false, "exercise": false,
                                 "coachBrief": "Keep it regular; give no training advice."},
                 "type": {"name": "Wick trimming", "icon": null, "aliases": ["wicking"], "setRecords": ["time"],
                          "totals": [], "headlineTotal": null, "better": "NEITHER"},
                 "session": {"date": "%s", "time": null, "minutes": 15, "distanceKm": null},
                 "reason": "They said they trim wicks daily."}
                """.formatted(day));
        JsonNode proposed = tools.proposeType(user.id(), input, SessionProposals.Source.ASSISTANT);
        String id = proposed.get("proposalId").stringValue();

        // Nothing saved: no new type, and no session logged.
        assertThat(typeCount(user)).isEqualTo(types);
        assertThat(entries(user, day)).isEmpty();
        JsonNode pending = api.body(api.get(CATEGORIES + "/proposals", user.accessToken()));
        assertThat(pending.get("proposals")).hasSize(1);
        assertThat(pending.get("proposals").get(0).get("kind").stringValue()).isEqualTo("TYPE");
        assertThat(pending.get("proposals").get(0).get("type").get("name").stringValue())
                .isEqualTo("Wick trimming");

        // Accepted: the category, the type, and the session, of that type, with no calories.
        var accepted = api.post(CATEGORIES + "/proposals/" + id + "/accept", user.accessToken(), Map.of());
        assertThat(accepted).hasStatusOk();
        assertThat(api.body(accepted).get("status").stringValue()).isEqualTo("ACCEPTED");
        assertThat(typeCount(user)).isEqualTo(types + 1);
        List<JsonNode> logged = entries(user, day);
        assertThat(logged).hasSize(1);
        JsonNode activity = logged.getFirst().get("activity");
        assertThat(activity.get("durationMin").intValue()).isEqualTo(15);
        assertThat(activity.get("activeKcal").isNull()).isTrue();
        assertThat(activity.get("session").get("type").stringValue()).isEqualTo("wick_trimming");
        assertThat(activity.get("session").get("category").stringValue()).isEqualTo("lanternwork");
        // Answered once only.
        assertThat(api.post(CATEGORIES + "/proposals/" + id + "/reject", user.accessToken(), Map.of()))
                .hasStatus(HttpStatus.CONFLICT);

        // A rejected one saves nothing.
        JsonNode another = tools.proposeType(user.id(), json.readTree("""
                        {"categoryKey": "lanternwork", "newCategory": null,
                         "type": {"name": "Glass polishing", "icon": null, "aliases": [], "setRecords": ["done"],
                                  "totals": [], "headlineTotal": null, "better": "NEITHER"},
                         "session": null, "reason": "They want to track it."}
                        """), SessionProposals.Source.COACH);
        api.post(
                CATEGORIES + "/proposals/" + another.get("proposalId").stringValue() + "/reject",
                user.accessToken(),
                Map.of());
        assertThat(typeCount(user)).isEqualTo(types + 1);

        // A type they already have isn't proposed again; a session is logged with it instead.
        assertThatThrownBy(() -> tools.proposeType(user.id(), json.readTree("""
                                {"categoryKey": "lanternwork", "newCategory": null,
                                 "type": {"name": "Wick trimming", "icon": null, "aliases": [], "setRecords": [],
                                          "totals": [], "headlineTotal": null, "better": "NEITHER"},
                                 "session": null, "reason": "Again."}
                                """), SessionProposals.Source.COACH))
                .isInstanceOf(ErrorResponseException.class);
        JsonNode done = tools.logSession(user.id(), json.readTree("""
                        {"typeKey": "wick_trimming",
                         "session": {"date": "%s", "time": "07:30", "minutes": 10, "distanceKm": null},
                         "description": null, "activeKcal": 40}
                        """.formatted(day)), LocalDate.now());
        assertThat(done.get("logged").booleanValue()).isTrue();
        assertThat(entries(user, day)).hasSize(2);
        // Calories only where the type burns energy.
        assertThat(entries(user, day).stream()
                        .allMatch(e -> e.get("activity").get("activeKcal").isNull()))
                .isTrue();
        // Never ahead of time: a planned session isn't logged.
        assertThatThrownBy(() -> tools.logSession(
                        user.id(), json.readTree("""
                                {"typeKey": "wick_trimming",
                                 "session": {"date": "%s", "time": null, "minutes": 10, "distanceKm": null},
                                 "description": null, "activeKcal": null}
                                """.formatted(LocalDate.now().plusDays(1))), LocalDate.now()))
                .isInstanceOf(ErrorResponseException.class);
    }

    @Test
    void anEntryAndATrainSessionTakeTheTypePicked() {
        TestUser user = Consents.consentedUser(api);
        JsonNode all = post(user, CATEGORIES, Map.of("name", "Driftcraft", "burnsEnergy", false, "exercise", false));
        String categoryId = category(all, "driftcraft").get("id").stringValue();
        all = post(
                user,
                CATEGORIES + "/" + categoryId + "/types",
                Map.of("name", "Raft tying", "setRecords", List.of("count")));
        String typeId =
                type(category(all, "driftcraft"), "raft_tying").get("id").stringValue();
        LocalDate day = LocalDate.now().minusDays(2);

        // Picked in Log: a word no type has, but the type picked.
        Map<String, Object> activity = new HashMap<>();
        activity.put("type", "knotting");
        activity.put("durationMin", 20);
        activity.put("sessionTypeId", typeId);
        assertThat(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "ACTIVITY",
                                        "occurredOn",
                                        day.toString(),
                                        "description",
                                        "Knots",
                                        "activity",
                                        activity)))))
                .hasStatus(HttpStatus.CREATED);
        assertThat(entries(user, day)
                        .getFirst()
                        .get("activity")
                        .get("session")
                        .get("type")
                        .stringValue())
                .isEqualTo("raft_tying");
        // A word that matches no type, with no pick, stays plain activity.
        assertThat(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "ACTIVITY",
                                        "occurredOn",
                                        day.toString(),
                                        "description",
                                        "Hauling",
                                        "activity",
                                        Map.of("type", "hauling", "durationMin", 30))))))
                .hasStatus(HttpStatus.CREATED);
        assertThat(entries(user, day).stream()
                        .filter(e -> e.get("description").stringValue().equals("Hauling"))
                        .findFirst()
                        .orElseThrow()
                        .get("activity")
                        .get("session")
                        .isNull())
                .isTrue();

        // In Train: the session takes the type, and its entry carries no calories.
        Instant start = Instant.now().minus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MINUTES);
        var started = api.post(
                "/api/v1/workouts",
                user.accessToken(),
                Map.of(
                        "id",
                        UUID.randomUUID().toString(),
                        "name",
                        "Rafts",
                        "startedAt",
                        start.toString(),
                        "sessionTypeId",
                        typeId));
        assertThat(started).hasStatus(HttpStatus.CREATED);
        JsonNode workout = api.body(started);
        assertThat(workout.get("sessionTypeId").stringValue()).isEqualTo(typeId);
        String workoutId = workout.get("id").stringValue();
        JsonNode done = api.body(api.post(
                "/api/v1/workouts/" + workoutId + "/finish",
                user.accessToken(),
                Map.of("endedAt", start.plus(30, ChronoUnit.MINUTES).toString())));
        JsonNode entry = api.body(api.get(
                "/api/v1/entries/" + done.get("summary").get("activityEntryId").stringValue(), user.accessToken()));
        assertThat(entry.get("activity").get("type").stringValue()).isEqualTo("raft_tying");
        assertThat(entry.get("activity").get("activeKcal").isNull()).isTrue();
        assertThat(entry.get("activity").get("session").get("category").stringValue())
                .isEqualTo("driftcraft");

        // A session with no type picked is what Train always was.
        var plain = api.body(api.post(
                "/api/v1/workouts",
                user.accessToken(),
                Map.of(
                        "id",
                        UUID.randomUUID().toString(),
                        "name",
                        "Plain",
                        "startedAt",
                        Instant.now().toString())));
        String existing = SessionCatalog.starter().existing();
        JsonNode types = api.body(api.get(CATEGORIES, user.accessToken()));
        String existingId = null;
        for (JsonNode c : types.get("categories")) {
            for (JsonNode t : c.get("types")) {
                if (t.get("key").stringValue().equals(existing)) {
                    existingId = t.get("id").stringValue();
                }
            }
        }
        assertThat(plain.get("sessionTypeId").stringValue()).isEqualTo(existingId);
        // Someone else's type can't be picked.
        TestUser other = Consents.consentedUser(api);
        api.get(CATEGORIES, other.accessToken());
        assertThat(api.post(
                        "/api/v1/workouts",
                        other.accessToken(),
                        Map.of("id", UUID.randomUUID().toString(), "name", "Theirs", "sessionTypeId", typeId)))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @Test
    void aPagesSessionsAreProposedAndSavedOnlyOnAYesOnceEachAndNeverAhead() {
        TestUser user = Consents.consentedUser(api);
        JsonNode all = post(user, CATEGORIES, Map.of("name", "Lanternwork", "burnsEnergy", true, "exercise", true));
        String categoryId = category(all, "lanternwork").get("id").stringValue();
        post(user, CATEGORIES + "/" + categoryId + "/types", Map.of("name", "Wick trimming"));
        LocalDate day = LocalDate.of(2026, 3, 2);
        String sessions = """
                [{"date": "%s", "time": "07:30", "minutes": 20, "distanceKm": null},
                 {"date": "%s", "time": null, "minutes": 35, "distanceKm": null}]
                """.formatted(day, day.plusDays(1));
        JsonNode input = json.readTree("""
                {"typeKey": "wick_trimming", "sessions": %s, "reason": "A made-up progress page."}
                """.formatted(sessions));
        String id = tools.proposePage(user.id(), input, SessionProposals.Source.ASSISTANT, day.plusDays(5))
                .get("proposalId")
                .stringValue();

        // Shown first, saved nothing.
        assertThat(entries(user, day)).isEmpty();
        JsonNode pending = api.body(api.get(CATEGORIES + "/proposals", user.accessToken()))
                .get("proposals")
                .get(0);
        assertThat(pending.get("kind").stringValue()).isEqualTo("PAGE");
        assertThat(pending.get("sessions")).hasSize(2);

        assertThat(api.post(CATEGORIES + "/proposals/" + id + "/accept", user.accessToken(), Map.of()))
                .hasStatusOk();
        List<JsonNode> logged = entries(user, day);
        assertThat(logged).hasSize(1);
        JsonNode entry = logged.getFirst();
        assertThat(entry.get("provenance").stringValue()).isEqualTo("ESTIMATED");
        assertThat(entry.get("activity").get("durationMin").intValue()).isEqualTo(20);
        // Even for a type that burns energy, a page's session carries no burn.
        assertThat(entry.get("activity").get("activeKcal").isNull()).isTrue();
        assertThat(entries(user, day.plusDays(1))).hasSize(1);

        // The same page again adds nothing.
        String again = tools.proposePage(user.id(), input, SessionProposals.Source.ASSISTANT, day.plusDays(5))
                .get("proposalId")
                .stringValue();
        api.post(CATEGORIES + "/proposals/" + again + "/accept", user.accessToken(), Map.of());
        assertThat(entries(user, day)).hasSize(1);

        // A page never shows a day ahead.
        assertThatThrownBy(() -> tools.proposePage(user.id(), input, SessionProposals.Source.ASSISTANT, day))
                .isInstanceOf(ErrorResponseException.class);
    }

    @Test
    void aPagesFiguresBecomeTheTypesTotalsOnTheDayReadAndNeverSessions() {
        TestUser user = Consents.consentedUser(api);
        JsonNode all = post(user, CATEGORIES, Map.of("name", "Lanternwork", "burnsEnergy", false, "exercise", false));
        String categoryId = category(all, "lanternwork").get("id").stringValue();
        post(user, CATEGORIES + "/" + categoryId + "/types", Map.of("name", "Wick trimming"));
        LocalDate day = LocalDate.of(2026, 3, 2);
        String figure = """
                {"typeKey": "wick_trimming", "sessions": [], "reason": "A made-up progress page.",
                 "totals": [{"key": "wicks_lit", "name": "Wicks lit", "unit": "wicks", "report": "LATEST",
                             "value": %s, "date": "%s"}]}
                """;
        String id = tools.proposePage(
                        user.id(), json.readTree(figure.formatted(12, day)), SessionProposals.Source.ASSISTANT, day)
                .get("proposalId")
                .stringValue();

        // Shown first, saved nothing.
        JsonNode pending = api.body(api.get(CATEGORIES + "/proposals", user.accessToken()))
                .get("proposals")
                .get(0);
        assertThat(pending.get("kind").stringValue()).isEqualTo("PAGE");
        assertThat(pending.get("totals").get(0).get("name").stringValue()).isEqualTo("Wicks lit");
        assertThat(type(category(api.body(api.get(CATEGORIES, user.accessToken())), "lanternwork"), "wick_trimming")
                        .get("totals"))
                .isEmpty();
        String metric = "sessions.lanternwork.wick_trimming.wicks_lit";

        assertThat(api.post(CATEGORIES + "/proposals/" + id + "/accept", user.accessToken(), Map.of()))
                .hasStatusOk();
        // A figure is never a session.
        assertThat(entries(user, day)).isEmpty();
        JsonNode total = type(
                        category(api.body(api.get(CATEGORIES, user.accessToken())), "lanternwork"), "wick_trimming")
                .get("totals")
                .get(0);
        assertThat(total.get("from").stringValue()).isEqualTo("RECORDED");
        JsonNode stat = api.body(api.get(
                "/api/v1/stats?metric=" + metric + "&window=range:" + day + ".." + day.plusDays(6)
                        + "&aggregation=last&series=true",
                user.accessToken()));
        assertThat(stat.get("value").doubleValue()).isEqualTo(12.0);
        assertThat(stat.get("series")).hasSize(1);
        assertThat(stat.get("provenanceMix").get("estimated").doubleValue()).isEqualTo(1.0);

        // Read again the same day, the new figure replaces the old one.
        String again = tools.proposePage(
                        user.id(), json.readTree(figure.formatted(15, day)), SessionProposals.Source.ASSISTANT, day)
                .get("proposalId")
                .stringValue();
        api.post(CATEGORIES + "/proposals/" + again + "/accept", user.accessToken(), Map.of());
        stat = api.body(api.get(
                "/api/v1/stats?metric=" + metric + "&window=range:" + day + ".." + day.plusDays(6)
                        + "&aggregation=last&series=true",
                user.accessToken()));
        assertThat(stat.get("value").doubleValue()).isEqualTo(15.0);
        assertThat(stat.get("series")).hasSize(1);

        // Never a day ahead, and never in place of a session's own measure.
        assertThatThrownBy(() -> tools.proposePage(
                        user.id(),
                        json.readTree(figure.formatted(15, day.plusDays(1))),
                        SessionProposals.Source.ASSISTANT,
                        day))
                .isInstanceOf(ErrorResponseException.class);
        assertThatThrownBy(() -> tools.proposePage(
                        user.id(),
                        json.readTree(figure.formatted(15, day).replace("wicks_lit", "minutes")),
                        SessionProposals.Source.ASSISTANT,
                        day))
                .isInstanceOf(ErrorResponseException.class);
    }

    private JsonNode post(TestUser user, String path, Map<String, Object> body) {
        var result = api.post(path, user.accessToken(), body);
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private JsonNode patch(TestUser user, String path, Map<String, Object> body) {
        var result = api.patch(path, user.accessToken(), body);
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private static JsonNode category(JsonNode all, String key) {
        for (JsonNode c : all.get("categories")) {
            if (c.get("key").stringValue().equals(key)) {
                return c;
            }
        }
        throw new AssertionError("No category " + key);
    }

    private static JsonNode type(JsonNode category, String key) {
        for (JsonNode t : category.get("types")) {
            if (t.get("key").stringValue().equals(key)) {
                return t;
            }
        }
        throw new AssertionError("No type " + key);
    }

    private int typeCount(TestUser user) {
        int n = 0;
        for (JsonNode c : api.body(api.get(CATEGORIES, user.accessToken())).get("categories")) {
            n += c.get("types").size();
        }
        return n;
    }

    private List<JsonNode> entries(TestUser user, LocalDate day) {
        JsonNode body =
                api.body(api.get("/api/v1/entries?from=" + day + "&to=" + day + "&kinds=ACTIVITY", user.accessToken()));
        List<JsonNode> out = new java.util.ArrayList<>();
        body.get("entries").forEach(out::add);
        return out;
    }
}
