package app.relentless.context.targets;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Reading Claude's suggested targets, with the goal a change would replace (D78). */
class TargetProposalTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void aChangeKeepsItsTagAndANewTargetHasNone() throws Exception {
        var targets = JSON.readTree("""
                [
                  {"name": "Target weight", "metric": "weight_kg", "comparator": "at_most", "value": 95,
                   "unit": "kg", "cadence": "by_date", "validTo": "2027-02-28", "replaces": "T1",
                   "rationale": "From the goals."},
                  {"name": "Daily steps", "metric": "steps", "comparator": "at_least", "value": 8000,
                   "unit": "steps", "cadence": "daily", "rationale": "From the goals."},
                  {"name": "Broken", "metric": "x", "comparator": "between", "value": 10, "valueHigh": 5,
                   "unit": "", "cadence": "daily", "rationale": "", "replaces": "T2"}
                ]""");

        var tagged = TargetProposal.taggedFrom(targets);

        assertThat(tagged).hasSize(2);
        assertThat(tagged.get(0).replaces()).isEqualTo("T1");
        assertThat(tagged.get(0).proposal().validTo()).hasToString("2027-02-28");
        assertThat(tagged.get(1).replaces()).isNull();
    }

    @Test
    void theSchemaAsksForReplacesOnlyWhenThereIsOne() {
        @SuppressWarnings("unchecked")
        var item = (java.util.Map<String, Object>) ((java.util.Map<String, Object>)
                        ((java.util.Map<String, Object>) TargetProposal.CHANGES_SCHEMA.get("properties"))
                                .get("targets"))
                .get("items");
        assertThat((java.util.List<String>) item.get("required")).doesNotContain("replaces");
        assertThat((java.util.Map<String, Object>) item.get("properties")).containsKey("replaces");
    }
}
