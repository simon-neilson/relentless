package app.relentless.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

/** The default section types file (FR-CTX-02, FR-CTX-05). */
class SectionTemplatesTest {

    @Test
    void theDefaultsAreTheTenTypesOfTheSpecInOrder() {
        assertThat(new SectionTemplates().all())
                .extracting(SectionTemplate::title)
                .containsExactly(
                        "Profile",
                        "Goals & phases",
                        "Health & medical",
                        "Training",
                        "Nutrition",
                        "Lifestyle & social",
                        "Events",
                        "Coach persona",
                        "Logging style",
                        "Reports");
    }

    @Test
    void defaultTaskScopesFollowTheSpec() {
        SectionTemplates templates = new SectionTemplates();

        // SPEC §6.2: the photo task gets Logging style and Nutrition only.
        assertThat(templates.all().stream().filter(t -> t.tasks().contains("photo")))
                .extracting(SectionTemplate::type)
                .containsExactly("nutrition", "logging_style");
        // Briefings get everything except Logging style.
        assertThat(templates.all().stream().filter(t -> !t.tasks().contains("briefing")))
                .extracting(SectionTemplate::type)
                .containsExactly("logging_style");
    }

    @Test
    void aTaskThatIsNotListedStopsTheFileLoading() {
        assertThatThrownBy(() -> load("""
                        version: 1
                        tasks: [ask]
                        sections:
                          - {type: profile, title: Profile, covers: Age, tasks: [ask, briefing]}
                        """))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("profile");
    }

    @Test
    void aDuplicateTypeStopsTheFileLoading() {
        assertThatThrownBy(() -> load("""
                        version: 1
                        tasks: [ask]
                        sections:
                          - {type: profile, title: Profile, covers: Age, tasks: [ask]}
                          - {type: profile, title: Again, covers: Age, tasks: [ask]}
                        """))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Duplicate");
    }

    private static SectionTemplates load(String yaml) {
        return new SectionTemplates(new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8)));
    }
}
