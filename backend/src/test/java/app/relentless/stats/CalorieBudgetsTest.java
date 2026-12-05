package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.stats.StatsApi.CalorieBudget;
import app.relentless.stats.StatsApi.TargetView;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The calorie budget against the cases the phone's and the web's tests run too (FR-TRD-07, D74), so
 * the three can't drift apart.
 */
class CalorieBudgetsTest {

    private static final Path CASES = Path.of("../testdata/calorie_budget.json");

    static Stream<Arguments> cases() throws IOException {
        JsonNode root = JsonMapper.builder().build().readTree(Files.readString(CASES));
        return root.get("cases")
                .valueStream()
                .map(c -> Arguments.of(c.get("name").stringValue(), c));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cases")
    void theSumsMatchTheSharedCase(String name, JsonNode c) {
        List<TargetView> targets = c.get("targets")
                .valueStream()
                .map(t -> new TargetView(
                        t.get("metric").stringValue(),
                        t.get("metric").stringValue(),
                        t.get("comparator").stringValue(),
                        t.get("value").doubleValue(),
                        "kcal"))
                .toList();

        CalorieBudget budget = CalorieBudgets.of(number(c.get("out")), number(c.get("eaten")), targets);

        JsonNode expected = c.get("budget");
        if (expected.isNull()) {
            assertThat(budget).isNull();
            return;
        }
        assertThat(budget).isNotNull();
        assertThat(budget.basis().name()).isEqualTo(expected.get("basis").stringValue());
        assertThat(budget.status().name()).isEqualTo(expected.get("status").stringValue());
        assertThat(budget.burn()).isEqualTo(expected.get("burn").doubleValue());
        assertThat(budget.targetDeficit())
                .isEqualTo(expected.get("targetDeficit").doubleValue());
        assertThat(budget.budget()).isEqualTo(expected.get("budget").doubleValue());
        assertThat(budget.eaten()).isEqualTo(expected.get("eaten").doubleValue());
        assertThat(budget.left()).isEqualTo(expected.get("left").doubleValue());
        assertThat(budget.deficit()).isEqualTo(expected.get("deficit").doubleValue());
        assertThat(budget.severity()).isEqualTo(expected.get("severity").doubleValue());
    }

    private static Double number(JsonNode node) {
        return node == null || node.isNull() ? null : node.doubleValue();
    }
}
