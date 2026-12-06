package app.relentless.coach.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.metrics.MetricSourceMap;
import app.relentless.sync.HealthConnectTypes;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Plain words for a cited figure (FR-COACH-06). */
class StatRefWordsTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final MetricSourceMap sources = new MetricSourceMap(new HealthConnectTypes());
    private final StatRefWords words =
            new StatRefWords(new ClassPathResource(StatRefWords.RESOURCE), List.of("get_stats"), sources);

    @Test
    void aMetricFigureIsNamedByItsLabelAndHowItWasSummedUp() {
        StatRef ref = words.describe(ref(
                "get_stats",
                json.createObjectNode().put("metric", "activity.steps").put("aggregation", "mean"),
                json.createObjectNode().put("label", "Steps"),
                Map.of("precise", 1.0, "estimated", 0.0, "reconstructed", 0.0)));

        assertThat(ref.name()).isEqualTo("Steps, daily average");
        assertThat(ref.origin()).isEqualTo(sources.sourceOf("activity.steps").about());
        assertThat(ref.quality()).isEqualTo(StatQuality.MEASURED);
    }

    @Test
    void aLabelledResultWithNoAggregationIsNamedByItsLabel() {
        StatRef ref = words.describe(ref(
                "get_stats",
                json.createObjectNode().put("figure", "bmr.estimate"),
                json.createObjectNode().put("label", "Resting burn"),
                null));

        assertThat(ref.name()).isEqualTo("Resting burn");
    }

    @Test
    void aMetricTheMapDoesNotKnowIsFedByLogging() {
        StatRef ref = words.describe(ref(
                "get_stats", json.createObjectNode().put("metric", "unknown.thing"), json.createObjectNode(), null));

        assertThat(ref.origin()).isEqualTo(StatRefWords.LOGGED);
        assertThat(ref.name()).isEqualTo("A figure from your data");
        assertThat(ref.quality()).isNull();
    }

    @Test
    void anyOtherFigureTakesItsToolsWords() {
        StatRef ref = words.describe(
                ref("get_session", json.createObjectNode().put("id", "x"), json.createObjectNode(), null));

        assertThat(ref.name()).isEqualTo("A session");
        assertThat(ref.origin()).isEqualTo("From the session you logged");
    }

    @Test
    void aToolWithNoWordsKeepsItsLabelAndNoOrigin() {
        StatRef ref = words.describe(ref("some_new_tool", json.createObjectNode(), json.createObjectNode(), null));

        assertThat(ref.name()).isEqualTo("what was asked");
        assertThat(ref.origin()).isNull();
    }

    @Test
    void everyCitableToolNeedsWords() {
        assertThatThrownBy(() -> new StatRefWords(
                        new ClassPathResource(StatRefWords.RESOURCE), List.of("get_stats", "brand_new"), sources))
                .hasMessageContaining("brand_new");
    }

    @Test
    void anEntryNeedsANameAndAnOrigin() {
        String yaml = "version: 1\ntools:\n  get_stats:\n    name: \"A figure\"\n";
        assertThatThrownBy(() -> new StatRefWords(
                        new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8)), List.of(), sources))
                .hasMessageContaining("get_stats");
    }

    @Test
    void qualityFollowsTheLargestShare() {
        assertThat(StatQuality.of(Map.of("precise", 0.6, "estimated", 0.4, "reconstructed", 0.0)))
                .isEqualTo(StatQuality.MOSTLY_MEASURED);
        assertThat(StatQuality.of(Map.of("precise", 0.2, "estimated", 0.7, "reconstructed", 0.1)))
                .isEqualTo(StatQuality.MOSTLY_ESTIMATED);
        assertThat(StatQuality.of(Map.of("precise", 0.1, "estimated", 0.2, "reconstructed", 0.7)))
                .isEqualTo(StatQuality.MOSTLY_FILLED_IN);
        assertThat(StatQuality.of(Map.of("precise", 0.0, "estimated", 0.0, "reconstructed", 0.0)))
                .isNull();
    }

    private StatRef ref(String tool, ObjectNode input, ObjectNode result, Map<String, Double> mix) {
        return new StatRef(
                "s1", tool, "what was asked", input, null, null, null, null, null, mix, result, null, null, null);
    }
}
