package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import app.relentless.training.TrainingMaths.Figures;
import app.relentless.training.TrainingMaths.Pair;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * SPEC §5.6 against its worked examples, the figures the design canvas's Train page shows: Push in
 * weeks 2 and 3 of the current block.
 */
class TrainingMathsTest {

    /** Unilateral Bench Machine, week 2 ("last week" on the live session screen). */
    private static final List<Figures> BENCH_WEEK_2 =
            List.of(set("98.2", 7), set("88.2", 6), set("78.2", 6), set("68.2", 7));

    /** Incline smith press, week 2 (the "Up next" preview). */
    private static final List<Figures> INCLINE_WEEK_2 =
            List.of(set("40", 11), set("40", 7), set("35", 6), set("30", 8));

    @Test
    void setVolumeIsCountedLoadTimesRepsAndWarmUpsDontCount() {
        assertThat(set("98.2", 7).volume()).isEqualByComparingTo("687.4");
        assertThat(new Figures(new BigDecimal("40"), 10, SetKind.WARMUP).volume())
                .isEqualByComparingTo("0");
        assertThat(new Figures(new BigDecimal("40"), 10, SetKind.DROP).volume()).isEqualByComparingTo("400");
    }

    @Test
    void exerciseVolumeMatchesTheBlockGrid() {
        // Block grid, week 2: Unilateral Bench Machine 2,163 and Incline smith press 1,170.
        assertThat(TrainingMaths.volume(BENCH_WEEK_2)).isEqualByComparingTo("2163.2");
        assertThat(TrainingMaths.volume(INCLINE_WEEK_2)).isEqualByComparingTo("1170");
    }

    @Test
    void percentChangeMatchesTheBlockGrid() {
        // Week 2 against week 1, as the grid shades them.
        assertThat(pct("2163", "2382")).isEqualTo(-9.2);
        assertThat(pct("1170", "1105")).isEqualTo(5.9);
        assertThat(pct("608", "631")).isEqualTo(-3.6);
        assertThat(pct("630", "577")).isEqualTo(9.2);
        assertThat(pct("631", "540")).isEqualTo(16.9);
        assertThat(pct("5202", "5235")).isEqualTo(-0.6);
        assertThat(pct("10718", "10967")).isEqualTo(-2.3);
        assertThat(pct("14187", "12624")).isEqualTo(12.4);
        // Nothing to compare with is null, never zero.
        assertThat(TrainingMaths.change(new BigDecimal("100"), null)).isNull();
        assertThat(TrainingMaths.change(new BigDecimal("100"), BigDecimal.ZERO)).isNull();
    }

    @Test
    void sessionAndWeekTotalsAddUp() {
        // Push, week 1 and week 2: the sum of the five exercises' volumes.
        assertThat(sum("2382", "1105", "631", "577", "540")).isEqualByComparingTo("5235");
        assertThat(sum("2163", "1170", "608", "630", "631")).isEqualByComparingTo("5202");
        // Week 1 across the five sessions (the grid shows 52,016 from unrounded session figures).
        assertThat(sum("5235", "10967", "12624", "10967", "12222")).isEqualByComparingTo("52015");
    }

    @Test
    void paceComparesTheSameSetsLastTime() {
        // Week 3, two sets in: 98.2 × 8 and 88.2 × 7 against 98.2 × 7 and 88.2 × 6.
        List<Pair> pairs =
                List.of(new Pair(set("98.2", 8), BENCH_WEEK_2.get(0)), new Pair(set("88.2", 7), BENCH_WEEK_2.get(1)));

        TrainingMaths.Pace pace = TrainingMaths.pace(pairs);

        assertThat(pace.today()).isEqualByComparingTo("1403");
        assertThat(pace.last()).isEqualByComparingTo("1216.6");
        assertThat(TrainingMaths.percent(pace.change())).isEqualTo(15.3);
        // "1,403 / 5,202 kg last Push": the header bar is 27% full.
        assertThat(1403.0 / 5202).isCloseTo(0.27, within(0.001));
    }

    @Test
    void setsWithNoCounterpartAreLeftOutOfThePace() {
        List<Pair> pairs = List.of(
                new Pair(set("98.2", 8), BENCH_WEEK_2.get(0)),
                new Pair(set("60", 10), null),
                new Pair(new Figures(new BigDecimal("40"), 10, SetKind.WARMUP), BENCH_WEEK_2.get(1)));

        TrainingMaths.Pace pace = TrainingMaths.pace(pairs);

        assertThat(pace.today()).isEqualByComparingTo("785.6");
        assertThat(pace.last()).isEqualByComparingTo("687.4");
        assertThat(TrainingMaths.pace(List.of()).change()).isNull();
    }

    @Test
    void theSessionSummaryMatches() {
        // Week 3 Push finished: 5,486 kg against 5,202, +5.5%; by exercise against week 2.
        assertThat(sum("2284", "1218", "640", "663", "681")).isEqualByComparingTo("5486");
        assertThat(pct("5486", "5202")).isEqualTo(5.5);
        assertThat(pct("2284", "2163")).isEqualTo(5.6);
        assertThat(pct("1218", "1170")).isEqualTo(4.1);
        assertThat(pct("640", "608")).isEqualTo(5.3);
        assertThat(pct("663", "630")).isEqualTo(5.2);
        assertThat(pct("681", "631")).isEqualTo(7.9);
    }

    @Test
    void epleyEstimatedOneRepMax() {
        // "Incline smith press · 42.5 × 9 · best est. 1RM 55.3 kg"
        assertThat(TrainingMaths.e1rm(new BigDecimal("42.5"), 9, 12)).isEqualByComparingTo("55.25");
        assertThat(TrainingMaths.e1rm(new BigDecimal("100"), 1, 12)).isEqualByComparingTo("103.33");
        assertThat(TrainingMaths.e1rm(new BigDecimal("100"), 13, 12)).isNull();
        assertThat(TrainingMaths.e1rm(new BigDecimal("100"), 0, 12)).isNull();
    }

    private static Figures set(String load, int reps) {
        return new Figures(new BigDecimal(load), reps, SetKind.WORKING);
    }

    private static Double pct(String current, String previous) {
        return TrainingMaths.percent(TrainingMaths.change(new BigDecimal(current), new BigDecimal(previous)));
    }

    private static BigDecimal sum(String... values) {
        BigDecimal total = BigDecimal.ZERO;
        for (String v : values) {
            total = total.add(new BigDecimal(v));
        }
        return total;
    }
}
