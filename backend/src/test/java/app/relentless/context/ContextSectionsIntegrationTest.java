package app.relentless.context;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** Context sections seeded from templates and read back (FR-CTX-01, FR-CTX-02, FR-CTX-05). */
class ContextSectionsIntegrationTest extends IntegrationTest {

    private static final String SECTIONS = "/api/v1/context/sections";

    @Test
    void aNewUserGetsAnEmptyDraftOfEveryDefaultSectionInOrder() {
        TestUser user = api.registerUser();

        JsonNode sections = sections(user);

        assertThat(sections.findValuesAsString("type"))
                .containsExactly(
                        "profile",
                        "goals_phases",
                        "health_medical",
                        "training",
                        "nutrition",
                        "lifestyle_social",
                        "events",
                        "coach_persona",
                        "logging_style",
                        "reports");
        JsonNode health = sections.get(2);
        assertThat(health.get("title").stringValue()).isEqualTo("Health & medical");
        assertThat(health.get("covers").stringValue()).startsWith("Conditions, medications");
        assertThat(health.get("bodyMd").stringValue()).isEmpty();
        assertThat(health.get("status").stringValue()).isEqualTo("DRAFT");
        assertThat(health.get("version").intValue()).isEqualTo(1);
        assertThat(health.get("validFrom").isNull()).isTrue();
        assertThat(health.get("validTo").isNull()).isTrue();
        assertThat(health.get("updatedAt").isNull()).isFalse();
        assertThat(health.get("taskScope").valueStream().map(JsonNode::stringValue))
                .containsExactly(
                        "assistant",
                        "context_extract",
                        "briefing",
                        "session_review",
                        "weekly_review",
                        "ask",
                        "working_ask");
    }

    @Test
    void readingAgainReturnsTheSameSectionsWithoutAddingAny() {
        TestUser user = api.registerUser();

        JsonNode first = sections(user);
        JsonNode second = sections(user);

        assertThat(second.findValuesAsString("id")).isEqualTo(first.findValuesAsString("id"));
        assertThat(sectionRows(user.id())).isEqualTo(10);
    }

    @Test
    void aSectionCanBeReadOnItsOwn() {
        TestUser user = api.registerUser();
        String id = sections(user).get(0).get("id").stringValue();

        JsonNode section = api.body(api.get(SECTIONS + "/" + id, user.accessToken()));

        assertThat(section.get("id").stringValue()).isEqualTo(id);
        assertThat(section.get("type").stringValue()).isEqualTo("profile");
    }

    @Test
    void anotherUsersSectionLooksLikeItDoesNotExist() {
        TestUser owner = api.registerUser();
        TestUser other = api.registerUser();
        String id = sections(owner).get(0).get("id").stringValue();

        assertThat(api.get(SECTIONS + "/" + id, other.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.get(SECTIONS + "/" + UUID.randomUUID(), owner.accessToken()))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(sections(other).findValuesAsString("id")).doesNotContain(id);
    }

    @Test
    void theExportIncludesContextSections() {
        TestUser user = api.registerUser();
        sections(user);

        JsonNode export = api.body(api.post("/api/v1/me/export", user.accessToken(), null));

        JsonNode context = export.get("sections").get("context");
        assertThat(context).hasSize(10);
        assertThat(context.findValuesAsString("type")).contains("profile", "reports");
    }

    @Test
    void deletingTheAccountDeletesItsSections() {
        TestUser user = api.registerUser();
        sections(user);

        ownerJdbc().update("delete from app.app_user where id = ?", user.id());

        assertThat(sectionRows(user.id())).isZero();
    }

    private JsonNode sections(TestUser user) {
        return api.body(api.get(SECTIONS, user.accessToken())).get("sections");
    }

    private static int sectionRows(UUID userId) {
        return ownerJdbc()
                .queryForObject("select count(*) from app.context_section where user_id = ?", Integer.class, userId);
    }
}
