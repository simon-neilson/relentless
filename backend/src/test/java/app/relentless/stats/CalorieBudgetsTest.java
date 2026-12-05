package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.stats.StatsApi.CalorieBudget;
import app.relentless.stats.source.Target;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The calorie budget against the cases the phone's and the web's tests run too (FR-TRD-07, D74), so
 * the three can't drift apart; and its default macro targets (FR-TRD-17) and the deficit on course
 * (FR-GOAL-04), with made-up figures.
 */
class CalorieBudgetsTest {

    private static final Target DEFICIT = new Target("Deficit", "energy.balance", "atMost", -500, "kcal");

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
        List<Target> targets = c.get("targets")
                .valueStream()
                .map(t -> new Target(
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

    @Test
    void defaultsSplitTheBudget() {
        CalorieBudget b = CalorieBudgets.of(2500.0, 0.0, List.of(DEFICIT));
        List<Target> d = CalorieBudgets.defaultMacros(b, List.of(DEFICIT), 0.25, 0.30, 14);
        // 2,000 kcal: protein 500 kcal = 125 g, fat 600 kcal = 66.7 g, carbs the other 900 kcal = 225 g.
        assertThat(d)
                .extracting(Target::metric)
                .containsExactly("intake.protein", "intake.carbs", "intake.fat", "intake.fibre");
        assertThat(d.get(0).value()).isEqualTo(125);
        assertThat(d.get(1).value()).isEqualTo(225);
        assertThat(d.get(2).value()).isCloseTo(66.67, Offset.offset(0.01));
        assertThat(d.get(3).value()).isEqualTo(28);
    }

    @Test
    void aProteinTargetOfYourOwnWinsAndTheRestFitAroundIt() {
        Target protein = new Target("Protein", "intake.protein", "atLeast", 200, "g");
        List<Target> own = List.of(DEFICIT, protein);
        CalorieBudget b = CalorieBudgets.of(2500.0, 0.0, own);
        List<Target> d = CalorieBudgets.defaultMacros(b, own, 0.25, 0.30, 14);
        assertThat(d).extracting(Target::metric).containsExactly("intake.carbs", "intake.fat", "intake.fibre");
        // 2,000 − 800 (protein) − 600 (fat) = 600 kcal of carbs = 150 g.
        assertThat(d.get(0).value()).isEqualTo(150);
    }

    @Test
    void withTwoProteinTargetsTheNewerOneIsTheAim() {
        // Targets come most recently changed first.
        Target newer = new Target("Daily protein", "intake.protein", "atLeast", 160, "g");
        Target older = new Target("Protein", "intake.protein", "atLeast", 200, "g");
        List<Target> own = List.of(DEFICIT, newer, older);
        CalorieBudget b = CalorieBudgets.of(2500.0, 0.0, own);
        List<Target> d = CalorieBudgets.defaultMacros(b, own, 0.25, 0.30, 14);
        // 2,000 − 640 (protein) − 600 (fat) = 760 kcal of carbs = 190 g.
        assertThat(d.get(0).value()).isEqualTo(190);
    }

    @Test
    void carbsNeverGoBelowZero() {
        Target protein = new Target("Protein", "intake.protein", "atLeast", 400, "g");
        List<Target> own = List.of(DEFICIT, protein);
        CalorieBudget b = CalorieBudgets.of(2500.0, 0.0, own);
        assertThat(CalorieBudgets.defaultMacros(b, own, 0.25, 0.30, 14).get(0).value())
                .isZero();
    }

    @Test
    void theDeficitOnCourseKeepsToTheTargetUntilEatingGoesOver() {
        CalorieBudget under = CalorieBudgets.of(2500.0, 700.0, List.of(DEFICIT));
        assertThat(CalorieBudgets.deficitOnCourse(under, true)).isEqualTo(500);
        assertThat(CalorieBudgets.deficitOnCourse(under, false)).isEqualTo(1800);
        CalorieBudget over = CalorieBudgets.of(2500.0, 2300.0, List.of(DEFICIT));
        assertThat(CalorieBudgets.deficitOnCourse(over, true)).isEqualTo(200);
    }
}
