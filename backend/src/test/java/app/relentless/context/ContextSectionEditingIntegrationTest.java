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

/** Editing context sections: versions, restore, sections of your own, encryption (FR-CTX-02 to FR-CTX-04, §9.2). */
class ContextSectionEditingIntegrationTest extends IntegrationTest {

    private static final String SECTIONS = "/api/v1/context/sections";
    private static final String HEALTH_NOTE = "Asthma since childhood. Salbutamol before hard sessions.";

    @Test
    void savingTextMakesANewVersionAndKeepsTheOldOne() {
        TestUser user = consentedUser();
        JsonNode profile = section(user, "profile");

        MvcTestResult result = change(user, profile, Map.of("bodyMd", "44, desk job, lifts three times a week."));

        assertThat(result).hasStatusOk();
        JsonNode saved = api.body(result);
        assertThat(saved.get("version").intValue()).isEqualTo(2);
        assertThat(saved.get("bodyMd").stringValue()).isEqualTo("44, desk job, lifts three times a week.");
        assertThat(saved.get("status").stringValue()).isEqualTo("DRAFT");

        JsonNode versions = versions(user, profile);
        assertThat(versions.findValues("version"))
                .extracting(JsonNode::intValue)
                .containsExactly(2, 1);
        assertThat(versions.get(0).get("changedBy").stringValue()).isEqualTo("USER");
        assertThat(versions.get(1).get("bodyMd").stringValue()).isEmpty();
        assertThat(auditActions(user.id())).contains("CONTEXT_SECTION_UPDATED");
    }

    @Test
    void aSectionNobodyHasChangedHasOneVersion() {
        TestUser user = consentedUser();

        JsonNode versions = versions(user, section(user, "training"));

        assertThat(versions).hasSize(1);
        assertThat(versions.get(0).get("version").intValue()).isEqualTo(1);
        assertThat(versionRows(user.id())).isZero();
    }

    @Test
    void onlyTheFieldsSentChange() {
        TestUser user = consentedUser();
        JsonNode goals = api.body(change(user, section(user, "goals_phases"), Map.of("bodyMd", "Reach 92 kg.")));

        JsonNode renamed = api.body(change(
                user,
                goals,
                Map.of(
                        "title",
                        "  Goals for 2027  ",
                        "status",
                        "ACTIVE",
                        "validity",
                        Map.of("from", "2026-12-01", "to", "2027-06-30"),
                        "taskScope",
                        List.of("briefing", "ask", "briefing"))));

        assertThat(renamed.get("title").stringValue()).isEqualTo("Goals for 2027");
        assertThat(renamed.get("bodyMd").stringValue()).isEqualTo("Reach 92 kg.");
        assertThat(renamed.get("status").stringValue()).isEqualTo("ACTIVE");
        assertThat(renamed.get("validFrom").stringValue()).isEqualTo("2026-12-01");
        assertThat(renamed.get("validTo").stringValue()).isEqualTo("2027-06-30");
        assertThat(renamed.get("taskScope").valueStream().map(JsonNode::stringValue))
                .containsExactly("briefing", "ask");

        // Validity is set as a pair, so a null date clears that side.
        Map<String, Object> openEnded = new HashMap<>();
        openEnded.put("from", "2026-12-01");
        openEnded.put("to", null);
        JsonNode cleared = api.body(change(user, renamed, Map.of("validity", openEnded)));

        assertThat(cleared.get("validFrom").stringValue()).isEqualTo("2026-12-01");
        assertThat(cleared.get("validTo").isNull()).isTrue();
        assertThat(cleared.get("title").stringValue()).isEqualTo("Goals for 2027");
        assertThat(cleared.get("version").intValue()).isEqualTo(4);
    }

    @Test
    void savingTheSameThingAgainMakesNoVersion() {
        TestUser user = consentedUser();
        JsonNode saved = api.body(change(user, section(user, "nutrition"), Map.of("bodyMd", "High protein.")));

        JsonNode again = api.body(change(user, saved, Map.of("bodyMd", "High protein.", "title", "Nutrition")));

        assertThat(again.get("version").intValue()).isEqualTo(2);
        assertThat(versions(user, saved)).hasSize(2);
    }

    @Test
    void aChangeMadeFromAnOlderVersionIsRefused() {
        TestUser user = consentedUser();
        JsonNode opened = section(user, "events");
        change(user, opened, Map.of("bodyMd", "Conference in March."));

        MvcTestResult stale = change(user, opened, Map.of("bodyMd", "Holiday in July."));

        assertThat(stale).hasStatus(HttpStatus.CONFLICT);
        assertThat(api.body(stale).get("currentVersion").intValue()).isEqualTo(2);
        assertThat(section(user, "events").get("bodyMd").stringValue()).isEqualTo("Conference in March.");
    }

    @Test
    void whatCannotBeSavedIsRefusedWithAReason() {
        TestUser user = consentedUser();
        JsonNode reports = section(user, "reports");

        assertThat(change(user, reports, Map.of("status", "ACTIVE"))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(change(user, reports, Map.of("title", "   "))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(change(user, reports, Map.of("title", "x".repeat(81)))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(change(user, reports, Map.of("bodyMd", "x".repeat(20_001)))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(change(user, reports, Map.of("taskScope", List.of("not_a_task"))))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(change(user, reports, Map.of("validity", Map.of("from", "2027-02-01", "to", "2027-01-01"))))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.patch(SECTIONS + "/" + id(reports), user.accessToken(), Map.of("bodyMd", "No version sent.")))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(section(user, "reports").get("version").intValue()).isEqualTo(1);
    }

    @Test
    void healthAndMedicalIsStoredEncryptedAndReadsOfItAreAudited() {
        TestUser user = consentedUser();
        JsonNode health = section(user, "health_medical");
        assertThat(health.get("sensitive").booleanValue()).isTrue();

        JsonNode saved = api.body(change(user, health, Map.of("bodyMd", HEALTH_NOTE)));

        assertThat(saved.get("bodyMd").stringValue()).isEqualTo(HEALTH_NOTE);
        Map<String, Object> row = ownerJdbc()
                .queryForMap("select body_md, body_encrypted from app.context_section where id = ?", uuid(health));
        assertThat(row.get("body_encrypted")).isEqualTo(true);
        assertSealed((byte[]) row.get("body_md"), "Asthma");
        assertThat(ownerJdbc()
                        .queryForList(
                                "select body_md from app.context_section_version where section_id = ? and version = 2",
                                byte[].class,
                                uuid(health)))
                .singleElement()
                .satisfies(stored -> assertSealed(stored, "Asthma"));
        assertThat(auditActions(user.id())).doesNotContain("SENSITIVE_CONTEXT_READ");

        assertThat(section(user, "health_medical").get("bodyMd").stringValue()).isEqualTo(HEALTH_NOTE);
        assertThat(versions(user, health).get(0).get("bodyMd").stringValue()).isEqualTo(HEALTH_NOTE);

        assertThat(auditActions(user.id()).stream().filter("SENSITIVE_CONTEXT_READ"::equals))
                .hasSize(2);
    }

    @Test
    void otherSectionsAreSealedButTheirReadsArentAudited() {
        TestUser user = consentedUser();
        JsonNode training = section(user, "training");
        assertThat(training.get("sensitive").booleanValue()).isFalse();

        change(user, training, Map.of("bodyMd", "Upper/lower split."));
        section(user, "training");

        assertSealed(
                ownerJdbc()
                        .queryForObject(
                                "select body_md from app.context_section where id = ?", byte[].class, uuid(training)),
                "Upper/lower");
        assertThat(auditActions(user.id())).doesNotContain("SENSITIVE_CONTEXT_READ");
    }

    @Test
    void anEarlierVersionComesBackAsANewVersion() {
        TestUser user = consentedUser();
        JsonNode first = api.body(change(user, section(user, "lifestyle_social"), Map.of("bodyMd", "No alcohol.")));
        JsonNode second =
                api.body(change(user, first, Map.of("bodyMd", "Two drinks at weekends.", "status", "ACTIVE")));

        MvcTestResult restored = restore(user, second, 2);

        assertThat(restored).hasStatusOk();
        JsonNode now = api.body(restored);
        assertThat(now.get("bodyMd").stringValue()).isEqualTo("No alcohol.");
        assertThat(now.get("version").intValue()).isEqualTo(4);
        // Restoring brings back what the section said, not whether it was active.
        assertThat(now.get("status").stringValue()).isEqualTo("ACTIVE");
        assertThat(versions(user, now).findValues("version"))
                .extracting(JsonNode::intValue)
                .containsExactly(4, 3, 2, 1);
        assertThat(auditActions(user.id())).contains("CONTEXT_SECTION_RESTORED");

        // The empty start can come back too, and an active section with nothing in it becomes a draft.
        JsonNode emptied = api.body(restore(user, now, 1));
        assertThat(emptied.get("bodyMd").stringValue()).isEmpty();
        assertThat(emptied.get("status").stringValue()).isEqualTo("DRAFT");

        assertThat(restore(user, emptied, 99)).hasStatus(HttpStatus.NOT_FOUND);
        // Restoring what the section already says changes nothing.
        assertThat(api.body(restore(user, emptied, 5)).get("version").intValue())
                .isEqualTo(5);
    }

    @Test
    void aSectionOfYourOwnCanBeAddedAndDeleted() {
        TestUser user = consentedUser();

        MvcTestResult created = api.post(SECTIONS, user.accessToken(), Map.of("title", " Supplements "));

        assertThat(created).hasStatus(HttpStatus.CREATED);
        JsonNode own = api.body(created);
        assertThat(own.get("title").stringValue()).isEqualTo("Supplements");
        assertThat(own.get("type").stringValue()).startsWith("custom_");
        assertThat(own.get("custom").booleanValue()).isTrue();
        assertThat(own.get("covers").isNull()).isTrue();
        assertThat(own.get("status").stringValue()).isEqualTo("DRAFT");
        assertThat(own.get("version").intValue()).isEqualTo(1);
        JsonNode all = sections(user);
        assertThat(all).hasSize(11);
        assertThat(all.get(10).get("title").stringValue()).isEqualTo("Supplements");

        change(user, own, Map.of("bodyMd", "Creatine 5 g a day."));
        assertThat(api.delete(SECTIONS + "/" + id(own), user.accessToken(), null))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(sections(user)).hasSize(10);
        assertThat(versionRows(user.id())).isZero();
        assertThat(auditActions(user.id())).contains("CONTEXT_SECTION_CREATED", "CONTEXT_SECTION_DELETED");
        assertThat(api.post(SECTIONS, user.accessToken(), Map.of("title", " "))).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aDefaultSectionCannotBeDeletedOnlyArchived() {
        TestUser user = consentedUser();
        JsonNode persona = section(user, "coach_persona");

        assertThat(api.delete(SECTIONS + "/" + id(persona), user.accessToken(), null))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(api.body(change(user, persona, Map.of("status", "ARCHIVED")))
                        .get("status")
                        .stringValue())
                .isEqualTo("ARCHIVED");
    }

    @Test
    void anotherUsersSectionCannotBeChangedOrRead() {
        TestUser owner = consentedUser();
        TestUser other = consentedUser();
        JsonNode own = api.body(api.post(SECTIONS, owner.accessToken(), Map.of("title", "Supplements")));
        String path = SECTIONS + "/" + id(own);

        assertThat(api.patch(path, other.accessToken(), Map.of("expectedVersion", 1, "bodyMd", "Not mine.")))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.get(path + "/versions", other.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.post(path + "/versions/1/restore", other.accessToken(), null))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.delete(path, other.accessToken(), null)).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(sections(owner)).hasSize(11);
    }

    @Test
    void withoutHealthDataConsentNothingIsSaved() {
        TestUser user = api.registerUser();
        JsonNode profile = section(user, "profile");

        assertThat(change(user, profile, Map.of("bodyMd", "44, desk job."))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(api.post(SECTIONS, user.accessToken(), Map.of("title", "Supplements")))
                .hasStatus(HttpStatus.FORBIDDEN);

        assertThat(sections(user)).hasSize(10);
        assertThat(section(user, "profile").get("version").intValue()).isEqualTo(1);
    }

    @Test
    void theExportHasEverySectionInTheClearWithItsHistory() {
        TestUser user = consentedUser();
        change(user, section(user, "health_medical"), Map.of("bodyMd", HEALTH_NOTE));

        JsonNode context = api.body(api.post("/api/v1/me/export", user.accessToken(), null))
                .get("sections")
                .get("context");

        JsonNode health = context.get(2);
        assertThat(health.get("section").get("type").stringValue()).isEqualTo("health_medical");
        assertThat(health.get("section").get("bodyMd").stringValue()).isEqualTo(HEALTH_NOTE);
        assertThat(health.get("versions")).hasSize(2);
        assertThat(health.get("versions").get(1).get("bodyMd").stringValue()).isEqualTo(HEALTH_NOTE);
        assertThat(context.get(0).get("versions")).isEmpty();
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

    private JsonNode sections(TestUser user) {
        return api.body(api.get(SECTIONS, user.accessToken())).get("sections");
    }

    private JsonNode section(TestUser user, String type) {
        for (JsonNode section : sections(user)) {
            if (section.get("type").stringValue().equals(type)) {
                return section;
            }
        }
        throw new AssertionError("No section of type " + type);
    }

    /** Sends the changes as made from the version of the section given. */
    private MvcTestResult change(TestUser user, JsonNode section, Map<String, Object> changes) {
        Map<String, Object> body = new HashMap<>(changes);
        body.put("expectedVersion", section.get("version").intValue());
        return api.patch(SECTIONS + "/" + id(section), user.accessToken(), body);
    }

    private MvcTestResult restore(TestUser user, JsonNode section, int version) {
        return api.post(SECTIONS + "/" + id(section) + "/versions/" + version + "/restore", user.accessToken(), null);
    }

    private JsonNode versions(TestUser user, JsonNode section) {
        return api.body(api.get(SECTIONS + "/" + id(section) + "/versions", user.accessToken()))
                .get("versions");
    }

    private static String id(JsonNode section) {
        return section.get("id").stringValue();
    }

    private static UUID uuid(JsonNode section) {
        return UUID.fromString(id(section));
    }

    private static List<String> auditActions(UUID userId) {
        return ownerJdbc()
                .queryForList("select action from app.audit_event where user_id = ? order by at", String.class, userId);
    }

    private static int versionRows(UUID userId) {
        return ownerJdbc()
                .queryForObject(
                        "select count(*) from app.context_section_version where user_id = ?", Integer.class, userId);
    }

    /** Encrypted with the person's key (FR-KEY-01), with no trace of the text. */
    private static void assertSealed(byte[] stored, String text) {
        assertThat(stored[0]).isEqualTo((byte) 1);
        assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1))
                .doesNotContain(text);
    }
}
