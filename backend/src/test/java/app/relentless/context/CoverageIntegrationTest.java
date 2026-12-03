package app.relentless.context;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/** Coverage checklists, set by hand, and stale sections (FR-INT-01, FR-INT-05, FR-CTX-07). */
class CoverageIntegrationTest extends IntegrationTest {

    private static final String COVERAGE = "/api/v1/context/coverage";
    private static final String SECTIONS = "/api/v1/context/sections";
    private static final String MEDICATION_NOTE = "Metformin 500 mg with breakfast.";

    @Test
    void everySectionStartsWithItsDefaultChecklistAndNothingCovered() {
        TestUser user = consentedUser();

        JsonNode coverage = coverage(user);

        assertThat(coverage.get("overallPercent").intValue()).isZero();
        JsonNode sections = coverage.get("sections");
        assertThat(sections).hasSize(10);
        JsonNode profile = sections.get(0);
        assertThat(profile.get("type").stringValue()).isEqualTo("profile");
        assertThat(profile.get("percent").intValue()).isZero();
        assertThat(profile.get("coreCovered").intValue()).isZero();
        assertThat(profile.get("coreTotal").intValue()).isEqualTo(3);
        assertThat(profile.get("stale").booleanValue()).isFalse();
        assertThat(profile.get("reviewIntervalDays").intValue()).isEqualTo(365);
        assertThat(profile.get("items").findValuesAsString("key"))
                .containsExactly(
                        "age_sex_height",
                        "current_weight",
                        "occupation_activity",
                        "training_history",
                        "sleep_pattern",
                        "household_constraints");
        JsonNode first = profile.get("items").get(0);
        assertThat(first.get("label").stringValue()).isEqualTo("Age, sex, height");
        assertThat(first.get("importance").stringValue()).isEqualTo("CORE");
        assertThat(first.get("status").stringValue()).isEqualTo("NOT_COVERED");
        assertThat(first.get("note").stringValue()).isEmpty();
        assertThat(first.get("custom").booleanValue()).isFalse();
        // Reading coverage first creates the sections, just as reading the sections does.
        assertThat(api.body(api.get(SECTIONS, user.accessToken())).get("sections"))
                .hasSize(10);
    }

    @Test
    void onlyCoreItemsCountAndAPartialOneEarnsHalf() {
        TestUser user = consentedUser();
        JsonNode events = section(user, "events");

        // Events has two core items: 2 of 4 earned.
        JsonNode one = api.body(set(user, events, "events_dates", "COVERED"));
        assertThat(one.get("percent").intValue()).isEqualTo(50);
        assertThat(one.get("coreCovered").intValue()).isEqualTo(1);

        // Plus half of the other: 3 of 4.
        assertThat(api.body(set(user, events, "event_treatment", "PARTIAL"))
                        .get("percent")
                        .intValue())
                .isEqualTo(75);

        // Profile: three core items, and three useful ones that are optional, so they don't count.
        JsonNode profile = section(user, "profile");
        assertThat(api.body(set(user, profile, "age_sex_height", "COVERED"))
                        .get("percent")
                        .intValue())
                .isEqualTo(33);
        assertThat(api.body(set(user, profile, "training_history", "COVERED"))
                        .get("percent")
                        .intValue())
                .isEqualTo(33);
        // Skipping counts as a gap, so it changes nothing.
        assertThat(api.body(set(user, profile, "sleep_pattern", "SKIPPED"))
                        .get("percent")
                        .intValue())
                .isEqualTo(33);
    }

    @Test
    void anItemThatIsNotRelevantIsLeftOutOfTheFigure() {
        TestUser user = consentedUser();
        JsonNode events = section(user, "events");
        set(user, events, "events_dates", "COVERED");

        JsonNode result = api.body(set(user, events, "event_treatment", "NOT_RELEVANT"));

        assertThat(result.get("percent").intValue()).isEqualTo(100);
        assertThat(result.get("coreCovered").intValue()).isEqualTo(1);
        assertThat(result.get("coreTotal").intValue()).isEqualTo(1);

        // Everything not relevant leaves nothing to measure.
        JsonNode none = api.body(set(user, events, "events_dates", "NOT_RELEVANT"));
        assertThat(none.get("percent").isNull()).isTrue();
    }

    @Test
    void theOverallFigurePoolsEveryItemOfSectionsThatArentArchived() {
        TestUser user = consentedUser();
        JsonNode events = section(user, "events");
        set(user, events, "events_dates", "COVERED");
        set(user, events, "event_treatment", "COVERED");

        // 4 earned of every core item's weight across the ten checklists: 30 core is 60.
        assertThat(coverage(user).get("overallPercent").intValue()).isEqualTo(6);

        // Archiving every other section leaves only Events, which is complete.
        for (JsonNode section : api.body(api.get(SECTIONS, user.accessToken())).get("sections")) {
            if (!section.get("type").stringValue().equals("events")) {
                assertThat(api.patch(
                                SECTIONS + "/" + id(section),
                                user.accessToken(),
                                Map.of("expectedVersion", section.get("version").intValue(), "status", "ARCHIVED")))
                        .hasStatusOk();
            }
        }
        JsonNode after = coverage(user);
        assertThat(after.get("overallPercent").intValue()).isEqualTo(100);
        assertThat(after.get("sections").get(0).get("sectionStatus").stringValue())
                .isEqualTo("ARCHIVED");
    }

    @Test
    void settingNotCoveredClearsTheStatusAndTheNote() {
        TestUser user = consentedUser();
        JsonNode nutrition = section(user, "nutrition");

        JsonNode noted = api.body(set(user, nutrition, "protein_target", "PARTIAL", "  About 160 g a day.  "));
        assertThat(item(noted, "protein_target").get("note").stringValue()).isEqualTo("About 160 g a day.");
        assertThat(stateRows(user.id())).isEqualTo(1);

        JsonNode cleared = api.body(set(user, nutrition, "protein_target", "NOT_COVERED"));

        assertThat(item(cleared, "protein_target").get("status").stringValue()).isEqualTo("NOT_COVERED");
        assertThat(item(cleared, "protein_target").get("note").stringValue()).isEmpty();
        assertThat(stateRows(user.id())).isZero();
    }

    @Test
    void theUserCanAddAndRemoveItemsOfTheirOwn() {
        TestUser user = consentedUser();
        JsonNode training = section(user, "training");
        String items = COVERAGE + "/" + id(training) + "/items";

        MvcTestResult added = api.post(
                items,
                user.accessToken(),
                Map.of(
                        "label",
                        "  Grip strength  ",
                        "hint",
                        "Dead hangs and farmer's carries",
                        "importance",
                        "CORE",
                        "reviewIntervalDays",
                        60));

        assertThat(added).hasStatus(HttpStatus.CREATED);
        JsonNode own = api.body(added).get("items").get(9);
        assertThat(own.get("label").stringValue()).isEqualTo("Grip strength");
        assertThat(own.get("hint").stringValue()).isEqualTo("Dead hangs and farmer's carries");
        assertThat(own.get("importance").stringValue()).isEqualTo("CORE");
        assertThat(own.get("reviewIntervalDays").intValue()).isEqualTo(60);
        assertThat(own.get("custom").booleanValue()).isTrue();
        String key = own.get("key").stringValue();
        assertThat(key).startsWith("own_");
        assertThat(api.body(added).get("coreTotal").intValue()).isEqualTo(6);

        assertThat(api.body(set(user, training, key, "COVERED"))
                        .get("coreCovered")
                        .intValue())
                .isEqualTo(1);

        MvcTestResult removed = api.delete(items + "/" + key, user.accessToken(), null);

        assertThat(removed).hasStatusOk();
        assertThat(api.body(removed).get("items")).hasSize(9);
        assertThat(api.body(removed).get("coreCovered").intValue()).isZero();
        assertThat(stateRows(user.id())).isZero();
    }

    @Test
    void aSectionOfTheUsersOwnHasOnlyTheItemsTheyAdd() {
        TestUser user = consentedUser();
        JsonNode own = api.body(api.post(SECTIONS, user.accessToken(), Map.of("title", "Climbing")));

        JsonNode empty = sectionCoverage(user, "Climbing");
        assertThat(empty.get("items")).isEmpty();
        assertThat(empty.get("percent").isNull()).isTrue();
        assertThat(empty.get("reviewIntervalDays").isNull()).isTrue();

        JsonNode added = api.body(api.post(
                COVERAGE + "/" + id(own) + "/items",
                user.accessToken(),
                Map.of("label", "Grades", "importance", "USEFUL")));
        // A useful item is optional, so there's still nothing to measure.
        assertThat(added.get("percent").isNull()).isTrue();
        assertThat(added.get("items").get(0).get("hint").stringValue()).isEmpty();
        assertThat(added.get("items").get(0).get("reviewIntervalDays").isNull()).isTrue();
    }

    @Test
    void aDefaultItemCannotBeRemovedAndAnUnknownOneCannotBeSet() {
        TestUser user = consentedUser();
        JsonNode profile = section(user, "profile");
        String items = COVERAGE + "/" + id(profile) + "/items";

        assertThat(api.delete(items + "/age_sex_height", user.accessToken(), null))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(api.delete(items + "/own_000000000000", user.accessToken(), null))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(set(user, profile, "favourite_colour", "COVERED")).hasStatus(HttpStatus.NOT_FOUND);
        // An item of another section's checklist isn't one of this section's.
        assertThat(set(user, profile, "protein_target", "COVERED")).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void whatCannotBeSavedIsRefusedWithAReason() {
        TestUser user = consentedUser();
        JsonNode profile = section(user, "profile");
        String item = COVERAGE + "/" + id(profile) + "/items/age_sex_height";
        String items = COVERAGE + "/" + id(profile) + "/items";

        assertThat(api.put(item, user.accessToken(), Map.of())).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.put(item, user.accessToken(), Map.of("status", "DONE"))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.put(item, user.accessToken(), Map.of("status", "COVERED", "note", "x".repeat(501))))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.post(items, user.accessToken(), Map.of("label", " ", "importance", "CORE")))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.post(items, user.accessToken(), Map.of("label", "Sleep")))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.post(
                        items,
                        user.accessToken(),
                        Map.of("label", "Sleep", "importance", "CORE", "reviewIntervalDays", 0)))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(stateRows(user.id())).isZero();
    }

    @Test
    void withoutHealthDataConsentNothingIsSaved() {
        TestUser user = api.registerUser();
        JsonNode profile = section(user, "profile");

        assertThat(set(user, profile, "age_sex_height", "COVERED")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(api.post(
                        COVERAGE + "/" + id(profile) + "/items",
                        user.accessToken(),
                        Map.of("label", "Shift work", "importance", "USEFUL")))
                .hasStatus(HttpStatus.FORBIDDEN);

        // Reading needs no consent: it stores nothing.
        assertThat(api.get(COVERAGE, user.accessToken())).hasStatusOk();
        assertThat(stateRows(user.id())).isZero();
    }

    @Test
    void anotherUsersChecklistCannotBeChanged() {
        TestUser owner = consentedUser();
        TestUser other = consentedUser();
        JsonNode profile = section(owner, "profile");

        assertThat(set(other, profile, "age_sex_height", "COVERED")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.post(
                        COVERAGE + "/" + id(profile) + "/items",
                        other.accessToken(),
                        Map.of("label", "Not mine", "importance", "CORE")))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.delete(COVERAGE + "/" + id(profile) + "/items/age_sex_height", other.accessToken(), null))
                .hasStatus(HttpStatus.NOT_FOUND);

        assertThat(coverage(owner).get("overallPercent").intValue()).isZero();
    }

    @Test
    void anActiveSectionIsStaleOnceItsReviewIntervalHasPassed() {
        TestUser user = consentedUser();
        JsonNode events = section(user, "events");
        api.patch(
                SECTIONS + "/" + id(events),
                user.accessToken(),
                Map.of("expectedVersion", 1, "bodyMd", "Bali in March.", "status", "ACTIVE"));
        assertThat(sectionCoverage(user, "Events").get("stale").booleanValue()).isFalse();

        // Events are reviewed every 30 days; this one last changed 31 days ago.
        ageSection(uuid(events), 31);

        JsonNode stale = sectionCoverage(user, "Events");
        assertThat(stale.get("stale").booleanValue()).isTrue();
        assertThat(stale.get("reviewIntervalDays").intValue()).isEqualTo(30);
    }

    @Test
    void aCoveredItemWithAShorterIntervalMakesTheSectionDueSooner() {
        TestUser user = consentedUser();
        JsonNode profile = section(user, "profile");
        api.patch(
                SECTIONS + "/" + id(profile),
                user.accessToken(),
                Map.of("expectedVersion", 1, "bodyMd", "44, desk job.", "status", "ACTIVE"));
        ageSection(uuid(profile), 100);
        // Profile is reviewed yearly, so 100 days is fine until the weight is recorded.
        assertThat(sectionCoverage(user, "Profile").get("stale").booleanValue()).isFalse();

        // Current weight is reviewed every 90 days.
        JsonNode result = api.body(set(user, profile, "current_weight", "COVERED"));

        assertThat(result.get("stale").booleanValue()).isTrue();
        assertThat(result.get("reviewIntervalDays").intValue()).isEqualTo(90);
    }

    @Test
    void draftsAreNeverStale() {
        TestUser user = consentedUser();
        JsonNode events = section(user, "events");

        ageSection(uuid(events), 400);

        assertThat(sectionCoverage(user, "Events").get("stale").booleanValue()).isFalse();
    }

    @Test
    void notesOnHealthAndMedicalAreStoredEncryptedAndReadsOfThemAreAudited() {
        TestUser user = consentedUser();
        JsonNode health = section(user, "health_medical");

        set(user, health, "medications", "COVERED", MEDICATION_NOTE);

        byte[] stored = ownerJdbc()
                .queryForObject(
                        "select note from app.coverage_state where user_id = ? and item_key = 'medications'",
                        byte[].class,
                        user.id());
        assertThat(stored[0]).isEqualTo((byte) 1);
        assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain("Metformin");
        assertThat(item(sectionCoverage(user, "Health & medical"), "medications")
                        .get("note")
                        .stringValue())
                .isEqualTo(MEDICATION_NOTE);
        assertThat(auditActions(user.id())).contains("SENSITIVE_CONTEXT_READ");

        // Notes on other sections are encrypted with the person's key too (SPEC FR-KEY-01).
        set(user, section(user, "nutrition"), "allergies", "COVERED", "No shellfish.");
        byte[] other = ownerJdbc()
                .queryForObject(
                        "select note from app.coverage_state where user_id = ? and item_key = 'allergies'",
                        byte[].class,
                        user.id());
        assertThat(other[0]).isEqualTo((byte) 1);
        assertThat(new String(other, java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain("shellfish");
    }

    @Test
    void theExportHasEveryChecklistWithNotesInTheClear() {
        TestUser user = consentedUser();
        set(user, section(user, "health_medical"), "medications", "COVERED", MEDICATION_NOTE);

        JsonNode coverage = api.body(api.post("/api/v1/me/export", user.accessToken(), null))
                .get("sections")
                .get("coverage");

        assertThat(coverage.get("sections")).hasSize(10);
        JsonNode health = coverage.get("sections").get(2);
        assertThat(health.get("type").stringValue()).isEqualTo("health_medical");
        assertThat(item(health, "medications").get("note").stringValue()).isEqualTo(MEDICATION_NOTE);
        assertThat(item(health, "medications").get("status").stringValue()).isEqualTo("COVERED");
    }

    @Test
    void deletingASectionOfTheUsersOwnDeletesItsChecklist() {
        TestUser user = consentedUser();
        JsonNode own = api.body(api.post(SECTIONS, user.accessToken(), Map.of("title", "Climbing")));
        JsonNode added = api.body(api.post(
                COVERAGE + "/" + id(own) + "/items",
                user.accessToken(),
                Map.of("label", "Grades", "importance", "CORE")));
        set(user, own, added.get("items").get(0).get("key").stringValue(), "COVERED");

        assertThat(api.delete(SECTIONS + "/" + id(own), user.accessToken(), null))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(stateRows(user.id())).isZero();
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select count(*) from app.coverage_template where user_id = ?",
                                Integer.class,
                                user.id()))
                .isZero();
    }

    /** A user who has agreed to everything, as someone past onboarding has. */
    private TestUser consentedUser() {
        TestUser user = api.registerUser();
        List<Map<String, Object>> decisions = List.of("TERMS", "PRIVACY", "HEALTH_DATA", "AI_PROCESSING").stream()
                .map(kind -> Map.<String, Object>of("kind", kind, "action", "GRANT", "version", 1))
                .toList();
        assertThat(api.post("/api/v1/me/consents", user.accessToken(), Map.of("decisions", decisions)))
                .hasStatusOk();
        return user;
    }

    private JsonNode coverage(TestUser user) {
        MvcTestResult result = api.get(COVERAGE, user.accessToken());
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private JsonNode sectionCoverage(TestUser user, String title) {
        for (JsonNode section : coverage(user).get("sections")) {
            if (section.get("title").stringValue().equals(title)) {
                return section;
            }
        }
        throw new AssertionError("No section called " + title);
    }

    private JsonNode section(TestUser user, String type) {
        for (JsonNode section : api.body(api.get(SECTIONS, user.accessToken())).get("sections")) {
            if (section.get("type").stringValue().equals(type)) {
                return section;
            }
        }
        throw new AssertionError("No section of type " + type);
    }

    private MvcTestResult set(TestUser user, JsonNode section, String key, String status) {
        return set(user, section, key, status, null);
    }

    private MvcTestResult set(TestUser user, JsonNode section, String key, String status, String note) {
        Map<String, Object> body = new HashMap<>();
        body.put("status", status);
        if (note != null) {
            body.put("note", note);
        }
        return api.put(COVERAGE + "/" + id(section) + "/items/" + key, user.accessToken(), body);
    }

    private static JsonNode item(JsonNode sectionCoverage, String key) {
        for (JsonNode item : sectionCoverage.get("items")) {
            if (item.get("key").stringValue().equals(key)) {
                return item;
            }
        }
        throw new AssertionError("No item " + key);
    }

    /** Moves the section's last change back by some days, as if time had passed. */
    private static void ageSection(UUID sectionId, int days) {
        ownerJdbc()
                .update(
                        "update app.context_section set updated_at = now() - make_interval(days => ?) where id = ?",
                        days,
                        sectionId);
    }

    private static String id(JsonNode section) {
        String key = section.has("sectionId") ? "sectionId" : "id";
        return section.get(key).stringValue();
    }

    private static UUID uuid(JsonNode section) {
        return UUID.fromString(id(section));
    }

    private static int stateRows(UUID userId) {
        return ownerJdbc()
                .queryForObject("select count(*) from app.coverage_state where user_id = ?", Integer.class, userId);
    }

    private static List<String> auditActions(UUID userId) {
        return ownerJdbc()
                .queryForList("select action from app.audit_event where user_id = ? order by at", String.class, userId);
    }
}
