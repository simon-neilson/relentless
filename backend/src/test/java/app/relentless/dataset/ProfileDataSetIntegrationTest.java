package app.relentless.dataset;

import static app.relentless.context.support.ContextFixtures.SECTIONS;
import static app.relentless.context.support.ContextFixtures.section;
import static app.relentless.context.support.ContextFixtures.sectionId;
import static app.relentless.context.support.ContextFixtures.write;
import static app.relentless.support.Consents.consentedUser;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.context.ai.ScriptedContextModel;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** Saving a profile data set and loading it into another account (temporary testing tool, O3). */
class ProfileDataSetIntegrationTest extends IntegrationTest {

    private static final String EXPORT = "/api/v1/me/dataset/export";
    private static final String IMPORT = "/api/v1/me/dataset/import";
    private static final String COVERAGE = "/api/v1/context/coverage";

    private static final String ASK_STRUCTURE = """
            {"itemUpdates": [], "message": "", "action": "ask",
             "question": {"itemKey": "program_structure", "type": "single_choice",
               "prompt": "How is your week split?", "why": "So reviews know what a normal week is.",
               "options": [{"value": "ppl", "label": "Push, pull, legs"}, {"value": "ul", "label": "Upper, lower"}],
               "followUp": false}}""";

    @Autowired
    private ScriptedContextModel claude;

    @Test
    void aSavedDataSetLoadsIntoAnotherAccountAsItWas() {
        TestUser source = consentedUser(api);
        api.patch(
                "/api/v1/me",
                source.accessToken(),
                Map.of("preferredName", "Sam", "units", "IMPERIAL", "heightCm", 180.5, "dob", "1990-04-01"));
        write(api, source, "training", "## Program\n\n- Push, pull, legs", "2026-01-01", null);
        write(api, source, "health_medical", "Made-up condition, made-up dose.");
        UUID training = sectionId(api, source, "training");
        UUID health = sectionId(api, source, "health_medical");
        JsonNode own = api.body(api.post(
                COVERAGE + "/" + training + "/items",
                source.accessToken(),
                Map.of("label", "Deload weeks", "hint", "How often you deload", "importance", "USEFUL")));
        String ownKey = own.get("items").findValuesAsString("key").stream()
                .filter(k -> k.startsWith("own_"))
                .findFirst()
                .orElseThrow();
        assertThat(api.put(
                        COVERAGE + "/" + training + "/items/program_structure",
                        source.accessToken(),
                        Map.of("status", "COVERED", "note", "Push, pull, legs")))
                .hasStatusOk();
        assertThat(api.put(
                        COVERAGE + "/" + training + "/items/" + ownKey,
                        source.accessToken(),
                        Map.of("status", "PARTIAL")))
                .hasStatusOk();
        assertThat(api.put(
                        COVERAGE + "/" + health + "/items/medications",
                        source.accessToken(),
                        Map.of("status", "COVERED", "note", "Made-up dose")))
                .hasStatusOk();
        assertThat(api.post(
                        "/api/v1/context/sections/" + training + "/targets",
                        source.accessToken(),
                        Map.of(
                                "name", "Training sessions",
                                "metric", "training_sessions",
                                "comparator", "AT_LEAST",
                                "value", 4,
                                "unit", "sessions",
                                "cadence", "WEEKLY")))
                .hasStatus(HttpStatus.CREATED);
        claude.answer(source.id(), ASK_STRUCTURE);
        assertThat(api.post("/api/v1/context/sections/" + training + "/interview", source.accessToken(), null))
                .hasStatusOk();

        MvcTestResult saved = api.post(EXPORT, source.accessToken(), null);
        assertThat(saved).hasStatusOk();
        assertThat(saved.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION))
                .startsWith("attachment; filename=\"relentless-dataset-");
        JsonNode file = api.body(saved);
        assertThat(file.get("kind").stringValue()).isEqualTo("relentless-profile-dataset");
        assertThat(file.get("formatVersion").intValue()).isEqualTo(DataSetMigrations.CURRENT);
        assertThat(api.text(saved)).doesNotContain(source.email(), "passwordHash");
        assertThat(file.get("profile").get("preferredName").stringValue()).isEqualTo("Sam");
        assertThat(api.text(saved))
                .as("sensitive text is in the clear in the person's own copy")
                .contains("Made-up condition", "Made-up dose");

        TestUser target = consentedUser(api);
        JsonNode result = load(target, file);
        assertThat(result.get("sections").intValue())
                .isEqualTo(file.get("sections").size());
        assertThat(result.get("ownItems").intValue()).isEqualTo(1);
        assertThat(result.get("coverageItems").intValue()).isEqualTo(3);
        assertThat(result.get("targets").intValue()).isEqualTo(1);
        assertThat(result.get("interviews").intValue()).isEqualTo(1);
        assertThat(result.get("notes")).isEmpty();
        assertThat(result.get("migratedFrom").isNull()).isTrue();

        JsonNode reloaded = api.body(api.post(EXPORT, target.accessToken(), null));
        assertThat(comparable(reloaded)).isEqualTo(comparable(file));
        assertThat(section(api, target, "health_medical").get("bodyMd").stringValue())
                .isEqualTo("Made-up condition, made-up dose.");
        assertThat(ownerJdbc()
                        .queryForObject(
                                "select body_encrypted from app.context_section where user_id = ? and type = ?",
                                Boolean.class,
                                target.id(),
                                "health_medical"))
                .as("sensitive text is stored encrypted in the new account")
                .isTrue();
        assertThat(api.body(api.get("/api/v1/context/interviews", target.accessToken()))
                        .get("interviews")
                        .findValuesAsString("status"))
                .containsExactly("PAUSED");
        assertThat(ownerJdbc()
                        .queryForList(
                                "select action from app.audit_event where user_id = ?", String.class, target.id()))
                .contains("DATASET_IMPORTED");

        JsonNode again = load(target, file);
        assertThat(List.of(
                        again.get("ownItems").intValue(),
                        again.get("targets").intValue(),
                        again.get("interviews").intValue()))
                .as("loading the same file again adds nothing")
                .containsOnly(0);
        assertThat(comparable(api.body(api.post(EXPORT, target.accessToken(), null))))
                .isEqualTo(comparable(file));
        assertThat(api.body(api.get(
                                SECTIONS + "/" + sectionId(api, target, "training") + "/versions",
                                target.accessToken()))
                        .get("versions")
                        .size())
                .as("the second load made no new version")
                .isEqualTo(2);
    }

    @Test
    void theSampleOfEachFormatStillLoads() throws IOException {
        for (int version = 1; version <= DataSetMigrations.CURRENT; version++) {
            TestUser user = consentedUser(api);
            String sample = new ClassPathResource("dataset/format-" + version + ".json")
                    .getContentAsString(StandardCharsets.UTF_8);

            JsonNode result = load(user, json.readTree(sample));

            assertThat(result.get("sections").intValue())
                    .as("format %d", version)
                    .isPositive();
            assertThat(section(api, user, "nutrition").get("bodyMd").stringValue())
                    .as("format %d", version)
                    .contains("made-up");
            assertThat(api.body(api.get("/api/v1/me", user.accessToken()))
                            .get("preferredName")
                            .stringValue())
                    .isEqualTo("Alex");
        }
    }

    @Test
    void otherFilesAreTurnedAway() {
        TestUser user = consentedUser(api);

        assertThat(api.post(IMPORT, user.accessToken(), Map.of("formatVersion", 1, "sections", List.of())))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.post(
                        IMPORT,
                        user.accessToken(),
                        Map.of("kind", "relentless-profile-dataset", "formatVersion", DataSetMigrations.CURRENT + 1)))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.post(IMPORT, user.accessToken(), List.of(1, 2))).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void itNeedsASignedInAccount() {
        assertThat(api.post(EXPORT, null, null)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(api.post(IMPORT, null, Map.of())).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    private JsonNode load(TestUser user, JsonNode file) {
        MvcTestResult result = api.post(IMPORT, user.accessToken(), file);
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    /** The file without what differs from one export to the next: the time, and interview ids. */
    private static JsonNode comparable(JsonNode file) {
        ObjectNode copy = (ObjectNode) file.deepCopy();
        copy.remove("exportedAt");
        for (JsonNode section : copy.get("sections")) {
            for (JsonNode interview : section.get("interviews")) {
                ((ObjectNode) interview).remove("id");
                ((ObjectNode) interview).remove("startedAt");
                // An open interview arrives paused.
                ((ObjectNode) interview).remove("status");
            }
        }
        return copy;
    }
}
