package app.relentless.fixtures;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.auth.FakeGoogleIdTokens;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/**
 * Records the API's answers the phone's test fakes are built from (mobile/test/fixtures/api/, read by
 * mobile/test/helpers/recorded.dart), and fails when the API no longer answers as recorded. See
 * {@link ApiRecorder}. Each test is one scenario, for one made-up account.
 *
 * <p>The app's clock is pinned at {@link #CLOCK_TIME} UTC today, so times the server stamps are the
 * same on every run.
 */
public class PhoneFixturesIntegrationTest extends IntegrationTest {

    public static final LocalTime CLOCK_TIME = LocalTime.of(1, 0);

    /** The day the recordings are made on, in UTC. */
    public static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);

    /** The moment the app's clock is pinned at while recording. */
    public static Instant pinnedAt() {
        return TODAY.atTime(CLOCK_TIME).toInstant(ZoneOffset.UTC);
    }

    /** The app's clock stands still for each scenario (IntegrationTest lets go of it after). */
    @BeforeEach
    void stopTheClock() {
        clock.pin(pinnedAt());
    }

    /** A new made-up account, signed in with Google, the way the phone first meets the API. */
    private ApiRecorder newAccount() {
        String email = "phone-fixtures-" + UUID.randomUUID() + "@example.com";
        MvcTestResult result =
                api.signInWithGoogle(FakeGoogleIdTokens.token(TestApi.newGoogleSubject(), email), api.newInviteCode());
        assertThat(result).hasStatusOk();
        TestApi.TestUser user = TestApi.TestUser.from(email, null, api.body(result));
        return new ApiRecorder(api, json, user, TODAY);
    }

    @Test
    void account() throws IOException {
        ApiRecorder r = newAccount();
        JsonNode consents = r.get("/api/v1/me/consents");
        r.post("/api/v1/me/consents", Map.of("decisions", ApiRecorder.grantAll(consents)));
        r.get("/api/v1/me");
        r.patch(
                "/api/v1/me",
                Map.of(
                        "preferredName", "Sam",
                        "dob", "1990-06-15",
                        "sex", "FEMALE",
                        "heightCm", 170.5,
                        "units", "METRIC",
                        "weekStart", "MONDAY"));
        r.get("/api/v1/settings");
        r.get("/api/v1/today/layout");
        // Food logged brings the food cards back (FR-TRD-12).
        r.post(
                "/api/v1/entries",
                Map.of(
                        "entries",
                        List.of(Map.of(
                                "kind", "FOOD",
                                "occurredOn", TODAY.toString(),
                                "description", "toast",
                                "provenance", "ESTIMATED",
                                "food", Map.of("mealSlot", "BREAKFAST", "kcal", 200, "proteinG", 6)))));
        r.get("/api/v1/today/layout");
        r.finish(
                "account",
                "A new account: consents before and after granting, the profile before and after"
                        + " it's filled in, the default settings, and Today's layout before and after food is logged.");
    }

    @Test
    void context() throws IOException {
        ApiRecorder r = newAccount();
        r.post("/api/v1/me/consents", Map.of("decisions", ApiRecorder.grantAll(r.get("/api/v1/me/consents"))));
        JsonNode sections = r.get("/api/v1/context/sections").get("sections");
        r.get("/api/v1/context/coverage");

        // Coverage as items are marked: core weighs 2, useful 1, partial earns half, not relevant
        // is left out (FR-INT-01).
        String events = id(sections, "events");
        String coverage = "/api/v1/context/coverage/" + events + "/items/";
        r.put(coverage + "events_dates", Map.of("status", "PARTIAL", "note", "A trip in March."));
        r.put(coverage + "events_dates", Map.of("status", "COVERED", "note", "  A trip in March.  "));
        r.put(coverage + "event_treatment", Map.of("status", "NOT_RELEVANT"));
        r.put(coverage + "events_dates", Map.of("status", "NOT_COVERED", "note", "Cleared with the status"));
        r.post(
                "/api/v1/context/coverage/" + events + "/items",
                Map.of("label", "  School holidays ", "hint", "", "importance", "USEFUL"));
        r.delete(coverage + "events_dates");
        r.get("/api/v1/context/coverage");

        // Saving a section: only from the version it was read at, and never active while empty.
        String profile = "/api/v1/context/sections/" + id(sections, "profile");
        r.patch(profile, Map.of("expectedVersion", 1, "status", "ACTIVE"));
        r.patch(profile, Map.of("expectedVersion", 2, "bodyMd", "Made-up notes."));
        r.patch(profile, Map.of("expectedVersion", 1, "bodyMd", "Made-up notes about work and sleep."));
        r.patch(profile, Map.of("expectedVersion", 2, "status", "ACTIVE"));
        r.get(profile + "/versions");
        r.finish(
                "context",
                "About you for a new account: its sections and checklists, coverage as items are marked"
                        + " and added, and a section saved.");
    }

    @Test
    void log() throws IOException {
        ApiRecorder r = newAccount();
        r.post("/api/v1/me/consents", Map.of("decisions", ApiRecorder.grantAll(r.get("/api/v1/me/consents"))));
        String day = "/api/v1/days/" + TODAY;
        r.get(day);
        JsonNode logged = r.post(
                "/api/v1/entries",
                Map.of(
                        "entries",
                        List.of(
                                Map.of(
                                        "kind",
                                        "FOOD",
                                        "occurredOn",
                                        TODAY.toString(),
                                        "description",
                                        "Flat white",
                                        "provenance",
                                        "ESTIMATED",
                                        "confidence",
                                        0.7,
                                        "food",
                                        Map.of(
                                                "mealSlot", "SNACK",
                                                "kcal", 120,
                                                "proteinG", 6,
                                                "carbsG", 9,
                                                "fatG", 6)),
                                Map.of(
                                        "kind",
                                        "MEASUREMENT",
                                        "occurredOn",
                                        TODAY.toString(),
                                        "time",
                                        "07:30",
                                        "measurement",
                                        Map.of("typeKey", "waist", "value", 88.5, "unit", "cm")),
                                Map.of(
                                        "kind", "ACTIVITY",
                                        "occurredOn", TODAY.toString(),
                                        "description", "Walk",
                                        "provenance", "ESTIMATED",
                                        "activity", Map.of("type", "walk", "durationMin", 30, "activeKcal", 140)))));
        String logChangeset = logged.get("changesetId").stringValue();
        String flatWhite =
                "/api/v1/entries/" + logged.get("entries").get(0).get("id").stringValue();
        r.get(flatWhite);
        r.patch(flatWhite, Map.of("description", "Large flat white", "food", Map.of("kcal", 180)));
        r.patch(flatWhite, Map.of("clearTime", true, "time", "08:15"));
        r.delete(flatWhite);
        r.post(flatWhite + "/restore", null);
        // Undoing a delete brings the entry back.
        String walk =
                "/api/v1/entries/" + logged.get("entries").get(2).get("id").stringValue();
        JsonNode deleted = r.delete(walk);
        r.post("/api/v1/changesets/" + deleted.get("changesetId").stringValue() + "/undo", Map.of());
        r.get(day);

        // Undoing the log once later changes touched it asks first, then keeps or drops them.
        String undo = "/api/v1/changesets/" + logChangeset;
        r.post(undo + "/undo", Map.of("conflictMode", "ASK"));
        r.get(undo);
        r.post(undo + "/undo", Map.of("conflictMode", "DISCARD_LATER"));
        r.get(day);

        // Closing a day, and opening it again.
        r.post(day + "/close", null);
        r.post(day + "/reopen", null);

        // A library food's chip: a tap logs one serve, the next adds one to the same entry, and the
        // day's amount can be set (D76).
        JsonNode banana = r.post(
                "/api/v1/library/foods",
                Map.of("name", "Banana", "basis", "PER_PIECE", "kcal", 105, "carbsG", 27, "provenance", "PRECISE"));
        String food = "/api/v1/library/foods/" + banana.get("id").stringValue();
        r.post(food + "/tap", Map.of("occurredOn", TODAY.toString()));
        r.post(food + "/tap", Map.of("occurredOn", TODAY.toString()));
        r.put(food + "/day", Map.of("occurredOn", TODAY.toString(), "quantity", 3));
        r.get("/api/v1/library/foods/day?date=" + TODAY);
        r.post(food + "/log", Map.of("occurredOn", TODAY.minusDays(1).toString()));
        r.get("/api/v1/library/foods");
        r.get("/api/v1/measurement-types");
        r.get(day);
        r.finish(
                "log",
                "The Log for a new account: food and a measurement logged, changed, deleted and brought"
                        + " back, the log undone over later changes, a day closed and reopened, and a"
                        + " library food tapped, set and logged.");
    }

    private static String id(JsonNode sections, String type) {
        for (JsonNode section : sections) {
            if (section.get("type").stringValue().equals(type)) {
                return section.get("id").stringValue();
            }
        }
        throw new AssertionError("No section of type " + type + " in " + List.of(sections));
    }
}
