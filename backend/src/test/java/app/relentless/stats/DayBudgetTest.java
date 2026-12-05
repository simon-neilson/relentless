package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.stats.source.Target;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The day's budget, its default macro targets (FR-TRD-17) and the deficit on course, with made-up figures. */
class DayBudgetTest {

    private static final Target DEFICIT = new Target("Deficit", "energy.balance", "atMost", -500, "kcal");

    @Test
    void theBudgetIsTheBurnLessTheTargetDeficit() {
        DayBudget b = DayBudget.of(2500.0, 700.0, List.of(DEFICIT)).orElseThrow();
        assertThat(b.budget()).isEqualTo(2000);
        assertThat(b.targetDeficit()).isEqualTo(500);
    }

    @Test
    void aDailyLimitIsTheBudgetWithNoTargetDeficit() {
        Target limit = new Target("Limit", "intake.kcal", "atMost", 1800, "kcal");
        DayBudget b = DayBudget.of(2500.0, null, List.of(limit)).orElseThrow();
        assertThat(b.budget()).isEqualTo(1800);
        assertThat(b.targetDeficit()).isEqualTo(700);
    }

    @Test
    void noBudgetWithoutABurnOrATarget() {
        assertThat(DayBudget.of(null, 100.0, List.of(DEFICIT))).isEmpty();
        assertThat(DayBudget.of(2500.0, 100.0, List.of())).isEmpty();
    }

    @Test
    void defaultsSplitTheBudget() {
        DayBudget b = DayBudget.of(2500.0, 0.0, List.of(DEFICIT)).orElseThrow();
        List<Target> d = b.defaultMacros(List.of(DEFICIT), 0.25, 0.30, 14);
        // 2,000 kcal: protein 500 kcal = 125 g, fat 600 kcal = 66.7 g, carbs the other 900 kcal = 225 g.
        assertThat(d)
                .extracting(Target::metric)
                .containsExactly("intake.protein", "intake.carbs", "intake.fat", "intake.fibre");
        assertThat(d.get(0).value()).isEqualTo(125);
        assertThat(d.get(1).value()).isEqualTo(225);
        assertThat(d.get(2).value()).isCloseTo(66.67, org.assertj.core.data.Offset.offset(0.01));
        assertThat(d.get(3).value()).isEqualTo(28);
    }

    @Test
    void aProteinTargetOfYourOwnWinsAndTheRestFitAroundIt() {
        Target protein = new Target("Protein", "intake.protein", "atLeast", 200, "g");
        List<Target> own = List.of(DEFICIT, protein);
        DayBudget b = DayBudget.of(2500.0, 0.0, own).orElseThrow();
        List<Target> d = b.defaultMacros(own, 0.25, 0.30, 14);
        assertThat(d).extracting(Target::metric).containsExactly("intake.carbs", "intake.fat", "intake.fibre");
        // 2,000 − 800 (protein) − 600 (fat) = 600 kcal of carbs = 150 g.
        assertThat(d.get(0).value()).isEqualTo(150);
    }

    @Test
    void carbsNeverGoBelowZero() {
        Target protein = new Target("Protein", "intake.protein", "atLeast", 400, "g");
        List<Target> own = List.of(DEFICIT, protein);
        DayBudget b = DayBudget.of(2500.0, 0.0, own).orElseThrow();
        assertThat(b.defaultMacros(own, 0.25, 0.30, 14).get(0).value()).isZero();
    }

    @Test
    void theDeficitOnCourseKeepsToTheTargetUntilEatingGoesOver() {
        DayBudget under = DayBudget.of(2500.0, 700.0, List.of(DEFICIT)).orElseThrow();
        assertThat(under.deficitOnCourse(true)).isEqualTo(500);
        assertThat(under.deficitOnCourse(false)).isEqualTo(1800);
        DayBudget over = DayBudget.of(2500.0, 2300.0, List.of(DEFICIT)).orElseThrow();
        assertThat(over.deficitOnCourse(true)).isEqualTo(200);
    }
}
