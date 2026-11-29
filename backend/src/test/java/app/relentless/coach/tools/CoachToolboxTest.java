package app.relentless.coach.tools;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.coach.CoachTask;
import app.relentless.coach.CoachTasks;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

class CoachToolboxTest {

    private final JsonMapper json = JsonMapper.builder().build();
    private final CoachTasks tasks = new CoachTasks();

    @Test
    void untilAMilestoneLandsItsToolSaysTheDataIsntConnected() {
        CoachToolbox toolbox = PendingToolsAccess.toolbox(List.of(), tasks, json);
        CoachTool stats = toolbox.forTask(tasks.get(CoachTask.BRIEFING)).getFirst();

        assertThat(stats.name()).isEqualTo("get_stats");
        assertThat(stats.placeholder()).isTrue();
        assertThat(stats.call(null).content().get("available").booleanValue()).isFalse();
    }

    @Test
    void theSharedWindowSchemaIsFilledIn() {
        CoachTool stats = new PendingTools(json).all().getFirst();

        @SuppressWarnings("unchecked")
        Map<String, Object> window =
                (Map<String, Object>) ((Map<String, Object>) stats.inputSchema().get("properties")).get("window");
        assertThat(window).containsKey("properties").containsEntry("type", "object");
    }

    @Test
    void aRealToolReplacesItsPlaceholder() {
        CoachTool real = tool("get_stats");
        CoachToolbox toolbox = PendingToolsAccess.toolbox(List.of(real), tasks, json);

        assertThat(toolbox.forTask(tasks.get(CoachTask.BRIEFING)).getFirst()).isSameAs(real);
    }

    @Test
    void aCitableResultGetsAReferenceThatLeadsItsResult() {
        CoachTool real = tool("get_stats");
        CoachToolbox toolbox = PendingToolsAccess.toolbox(List.of(real), tasks, json);
        StatRefs refs = new StatRefs();
        ObjectNode input = json.createObjectNode().put("metric", "weight.trend").put("aggregation", "last");
        input.putObject("window").put("kind", "lastDays").put("days", 7);

        ToolResult result =
                toolbox.execute(real, new ToolCall(null, CoachTask.ASK, input, null, null, null, new RunNotes()), refs);

        assertThat(json.writeValueAsString(result.content())).startsWith("{\"ref\":\"s1\",\"value\":99.8");
        assertThat(refs.all()).singleElement().satisfies(ref -> {
            assertThat(ref.label()).isEqualTo("weight.trend · last · last 7 days");
            assertThat(ref.result().has("series")).isFalse();
            assertThat(ref.to()).hasToString("2026-11-28");
        });
    }

    @Test
    void theEnginesWindowSpecsAreDescribedPlainly() {
        assertThat(StatLabels.spec("last:30")).isEqualTo("last 30 days");
        assertThat(StatLabels.spec("last:30@2026-08-08")).isEqualTo("last 30 days to 2026-08-08");
        assertThat(StatLabels.spec("range:2026-01-01..2026-02-14")).isEqualTo("2026-01-01 to 2026-02-14");
        assertThat(StatLabels.spec("week")).isEqualTo("this week");
        assertThat(StatLabels.spec("month:2026-08")).isEqualTo("month 2026-08");
        assertThat(StatLabels.spec("since:2026-01-01")).isEqualTo("since 2026-01-01");
        assertThat(StatLabels.spec("all")).isEqualTo("all time");
        ObjectNode input =
                json.createObjectNode().put("metric", "intake.protein").put("aggregation", "mean");
        input.put("window", "last:7");
        assertThat(StatLabels.describe("get_stats", input)).isEqualTo("intake.protein · mean · last 7 days");
    }

    @Test
    void theCoachsOwnToolsComeFirstThenConnectedToolsThenStandIns() {
        CoachTool fixture = tool("get_stats");
        CoachTool engine = tool("get_stats");
        CoachTool sync = tool("get_sync_status");
        CoachTasks tasks = this.tasks;
        PendingTools pending = new PendingTools(json);

        CoachToolbox withFixture = new CoachToolbox(
                PendingToolsAccess.withNoOps(List.of(fixture), tasks, json),
                ConnectedTools.of(List.of(engine, sync)),
                pending,
                tasks,
                json);
        CoachToolbox withoutFixture = new CoachToolbox(
                PendingToolsAccess.withNoOps(List.of(), tasks, json),
                ConnectedTools.of(List.of(engine, sync)),
                pending,
                tasks,
                json);

        List<CoachTool> briefing = withFixture.forTask(tasks.get(CoachTask.BRIEFING));
        assertThat(briefing.getFirst()).isSameAs(fixture);
        assertThat(briefing).contains(sync);
        assertThat(withoutFixture.forTask(tasks.get(CoachTask.BRIEFING)).getFirst())
                .isSameAs(engine);
    }

    private CoachTool tool(String name) {
        return new CoachTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return name;
            }

            @Override
            public Map<String, Object> inputSchema() {
                return Map.of("type", "object", "properties", Map.of(), "required", List.of());
            }

            @Override
            public boolean citable() {
                return true;
            }

            @Override
            public ToolResult call(ToolCall call) {
                ObjectNode result = json.createObjectNode().put("value", 99.8).put("unit", "kg");
                result.putObject("window").put("from", "2026-11-22").put("to", "2026-11-28");
                result.putArray("series").add(1);
                return ToolResult.ok(result);
            }
        };
    }
}
