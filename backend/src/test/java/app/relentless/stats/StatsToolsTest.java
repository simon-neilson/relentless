package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.stats.tools.ReadTool;
import app.relentless.stats.tools.StatsTools;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

/** get_stats and get_trend, as Claude calls them (SPEC §6.4). */
@Import(FakeEntriesConfig.class)
class StatsToolsTest extends IntegrationTest {

    @Autowired
    private StatsTools tools;

    @Autowired
    private FakeEntries entries;

    @Test
    void bothToolsAnswerWithCoverage() {
        TestUser user = api.registerUser();
        entries.loadSheetFixture(user.id());
        List<ReadTool> all = tools.tools();
        assertThat(all).extracting(ReadTool::name).containsExactly("get_stats", "get_trend");
        assertThat(all.getFirst().inputSchema().get("required").toString()).contains("aggregation");

        JsonNode stats = all.getFirst()
                .call(
                        user.id(),
                        json.readTree(
                                "{\"metric\":\"alcohol.days\",\"window\":\"month:2026-03\",\"aggregation\":\"perWeek\"}"));
        assertThat(stats.get("value").doubleValue()).isZero();
        assertThat(stats.has("coverage")).isTrue();

        JsonNode trend =
                all.get(1).call(user.id(), json.readTree("{\"metric\":\"weight.trend\",\"window\":\"month:2026-03\"}"));
        assertThat(trend.get("change").doubleValue()).isNegative();
    }

    @Test
    void badInputIsAnIllegalArgument() {
        TestUser user = api.registerUser();
        ReadTool getStats = tools.tools().getFirst();

        assertThatThrownBy(() -> getStats.call(user.id(), json.readTree("{\"metric\":\"intake.kcal\"}")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("window");
        assertThatThrownBy(() -> getStats.call(
                        user.id(),
                        json.readTree("{\"metric\":\"intake.kcal\",\"window\":\"soon\",\"aggregation\":\"mean\"}")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
