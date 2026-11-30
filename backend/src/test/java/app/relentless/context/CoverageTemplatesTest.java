package app.relentless.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

/** The default coverage checklists file (FR-INT-01, SPEC Appendix A). */
class CoverageTemplatesTest {

    private static final String ONE_SECTION = """
            version: 1
            tasks: [ask]
            sections:
              - {type: profile, title: Profile, covers: Age, tasks: [ask]}
            """;

    private final SectionTemplates sections = new SectionTemplates();

    @Test
    void everyDefaultSectionHasTheChecklistOfAppendixA() {
        CoverageTemplates templates = new CoverageTemplates(sections);

        // Core and useful items for each section, counted from Appendix A.
        assertThat(sections.all().stream().map(section -> {
                    List<ChecklistItem> items =
                            templates.find(section.type()).orElseThrow().items();
                    long core = items.stream()
                            .filter(item -> item.importance() == Importance.CORE)
                            .count();
                    return section.type() + " " + core + "+" + (items.size() - core);
                }))
                .containsExactly(
                        "profile 3+3",
                        "goals_phases 4+3",
                        "health_medical 3+5",
                        "training 5+4",
                        "nutrition 2+6",
                        "lifestyle_social 2+3",
                        "events 2+0",
                        "coach_persona 3+2",
                        "logging_style 3+2",
                        "reports 3+2");
    }

    @Test
    void itemsKeepTheOrderAndWordingOfTheSpec() {
        Checklist events = new CoverageTemplates(sections).find("events").orElseThrow();

        assertThat(events.items())
                .extracting(ChecklistItem::label)
                .containsExactly(
                        "Upcoming or recent travel, illness or holidays, with dates", "How each one should be treated");
        assertThat(events.items())
                .allMatch(item -> !item.custom() && !item.hint().isBlank());
        assertThat(events.reviewDays()).isEqualTo(30);
    }

    @Test
    void aTypeTheUserAddedHasNoDefaultChecklist() {
        assertThat(new CoverageTemplates(sections).find("custom_0123456789ab")).isEmpty();
    }

    @Test
    void aSectionWithoutAChecklistStopsTheFileLoading() {
        assertThatThrownBy(() -> load("""
                        version: 1
                        weights: {core: 2, useful: 1}
                        partialCredit: 0.5
                        checklists: []
                        """))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("profile has no checklist");
    }

    @Test
    void aChecklistForAnUnknownSectionStopsTheFileLoading() {
        assertThatThrownBy(() -> load(file("""
                          - section: hobbies
                            items:
                              - {key: chess, label: Chess, hint: How often, importance: useful}
                        """)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("hobbies");
    }

    @Test
    void aBadItemStopsTheFileLoading() {
        assertThatThrownBy(() -> load(profile("{key: age, label: Age, hint: How old, importance: vital}")))
                .hasMessageContaining("core or useful");
        assertThatThrownBy(() -> load(profile("{key: Age, label: Age, hint: How old, importance: core}")))
                .hasMessageContaining("key");
        assertThatThrownBy(() -> load(profile("{key: own_age, label: Age, hint: How old, importance: core}")))
                .hasMessageContaining("own_");
        assertThatThrownBy(() -> load(profile("{key: age, label: Age, importance: core}")))
                .hasMessageContaining("hint");
        assertThatThrownBy(
                        () -> load(profile("{key: age, label: Age, hint: How old, importance: core, reviewDays: 0}")))
                .hasMessageContaining("reviewDays");
        assertThatThrownBy(() -> load(profile("{key: age, label: Age, hint: How old, importance: core}")
                        + "      - {key: age, label: Again, hint: How old, importance: core}\n"))
                .hasMessageContaining("twice");
    }

    @Test
    void theWeightsMustMakeSense() {
        assertThatThrownBy(() -> load("""
                        version: 1
                        weights: {core: 0, useful: 1}
                        partialCredit: 0.5
                        checklists: []
                        """)).hasMessageContaining("weights");
        assertThatThrownBy(() -> load("""
                        version: 1
                        weights: {core: 2, useful: 1}
                        partialCredit: 1.5
                        checklists:
                          - section: profile
                            items:
                              - {key: age, label: Age, hint: How old, importance: core}
                        """)).hasMessageContaining("partialCredit");
    }

    @Test
    void aGoodFileLoads() {
        CoverageTemplates templates =
                load(profile("{key: age, label: Age, hint: How old, importance: core, reviewDays: 90}"));

        assertThat(templates.find("profile").orElseThrow().items())
                .containsExactly(new ChecklistItem("age", "Age", "How old", Importance.CORE, 90, false));
    }

    /** A file whose only checklist is Profile's, with one item written as a YAML flow mapping. */
    private static String profile(String item) {
        return file("  - section: profile\n    items:\n      - " + item + "\n");
    }

    private static String file(String checklists) {
        return "version: 1\nweights: {core: 2, useful: 1}\npartialCredit: 0.5\nchecklists:\n" + checklists;
    }

    private static CoverageTemplates load(String yaml) {
        SectionTemplates oneSection =
                new SectionTemplates(new ByteArrayResource(ONE_SECTION.getBytes(StandardCharsets.UTF_8)));
        return new CoverageTemplates(new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8)), oneSection);
    }
}
