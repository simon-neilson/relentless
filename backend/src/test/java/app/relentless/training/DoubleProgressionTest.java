package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.training.Progression.Done;
import app.relentless.training.Progression.Input;
import app.relentless.training.Progression.Suggestion;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** Suggested weights by double progression (FR-TRN-09, SPEC §5.6). */
class DoubleProgressionTest {

    private final DoubleProgression progression = new DoubleProgression();

    @Test
    void withinTheRangeItSuggestsTheSameAgain() {
        // The first set: last week 78.2 × 6 in a 6–10 range: "suggested 78.2 × 6".
        assertThat(suggest(done("78.2", 6), null, null, "10", 6, 10)).isEqualTo(s("78.2", 6, "LAST_TIME"));
        assertThat(suggest(done("68.2", 7), null, null, "10", 6, 10)).isEqualTo(s("68.2", 7, "LAST_TIME"));
    }

    @Test
    void laterSetsKeepTheWeightJustUsed() {
        // Set 2 was 88.2 × 7; last week's set 3 was 78.2 × 6. Set 3 stays at 88.2.
        assertThat(suggest(done("78.2", 6), done("88.2", 7), s("88.2", 6, "LAST_TIME"), "10", 6, 10))
                .isEqualTo(s("88.2", 7, "EARLIER_TODAY"));
        // Last week's set 3 at the same weight: aim for its reps.
        assertThat(suggest(done("88.2", 9), done("88.2", 7), null, "10", 6, 10))
                .isEqualTo(s("88.2", 9, "EARLIER_TODAY"));
        // Even when last week's set topped the range, the weight doesn't jump mid-session.
        assertThat(suggest(done("88.2", 12), done("88.2", 8), null, "10", 6, 10))
                .isEqualTo(s("88.2", 12, "EARLIER_TODAY"));
    }

    @Test
    void atTheTopOfTheRangeItAddsAStep() {
        // Incline smith press, 40 × 11 in a 6–10 range, step 2.5.
        assertThat(suggest(done("40", 11), null, null, "2.5", 6, 10)).isEqualTo(s("42.5", 6, "LAST_TIME"));
        assertThat(suggest(done("40", 10), null, null, "2.5", 6, 10)).isEqualTo(s("42.5", 6, "LAST_TIME"));
    }

    @Test
    void wellBelowTheRangeItDropsAStep() {
        assertThat(suggest(done("40", 4), null, null, "2.5", 6, 10)).isEqualTo(s("37.5", 6, "LAST_TIME"));
        // One rep short isn't enough to drop (threshold 2).
        assertThat(suggest(done("40", 5), null, null, "2.5", 6, 10)).isEqualTo(s("40", 5, "LAST_TIME"));
    }

    @Test
    void aSetWellShortOfItsSuggestionKeepsTheWeightUnlessTheFatigueDropIsOn() {
        Suggestion setTwo = s("88.2", 6, "LAST_TIME");
        // Off (0, the default): set 2 came in at 4, two short, and set 3 still keeps 88.2.
        assertThat(progression.suggest(
                        new Input(done("78.2", 6), done("88.2", 4), setTwo, bd("10"), 6, 10, null, false, 2, 0)))
                .isEqualTo(s("88.2", 4, "EARLIER_TODAY"));
        // On at 2: set 3 drops a step from today's 88.2.
        assertThat(suggest(done("78.2", 6), done("88.2", 4), setTwo, "10", 6, 10))
                .isEqualTo(s("78.2", 4, "EARLIER_TODAY"));
        // 88.2 × 7 beat its suggestion: no change.
        assertThat(suggest(done("78.2", 6), done("88.2", 7), setTwo, "10", 6, 10))
                .isEqualTo(s("88.2", 7, "EARLIER_TODAY"));
    }

    @Test
    void withNoHistoryItUsesTheStartingLoadThenTodaysSetThenNothing() {
        Input withStart = new Input(null, null, null, bd("5"), 8, 12, bd("60"), false, 2, 2);
        assertThat(progression.suggest(withStart)).isEqualTo(s("60", 8, "START_LOAD"));
        assertThat(suggest(null, done("60", 9), null, "5", 8, 12)).isEqualTo(s("60", 9, "EARLIER_TODAY"));
        assertThat(suggest(null, null, null, "5", 8, 12)).isEqualTo(Suggestion.NONE);
    }

    @Test
    void forAnAssistedExerciseHarderMeansLessAssist() {
        Input input = new Input(done("30", 10), null, null, bd("5"), 6, 10, null, true, 2, 2);
        assertThat(progression.suggest(input)).isEqualTo(s("25", 6, "LAST_TIME"));
        Input struggling = new Input(done("30", 3), null, null, bd("5"), 6, 10, null, true, 2, 2);
        assertThat(progression.suggest(struggling)).isEqualTo(s("35", 6, "LAST_TIME"));
    }

    @Test
    void neverBelowZero() {
        assertThat(suggest(done("2", 2), null, null, "5", 8, 12)).isEqualTo(s("0", 8, "LAST_TIME"));
    }

    private Suggestion suggest(Done last, Done earlier, Suggestion earlierSuggested, String step, int min, int max) {
        return progression.suggest(new Input(last, earlier, earlierSuggested, bd(step), min, max, null, false, 2, 2));
    }

    private static Done done(String load, int reps) {
        return new Done(bd(load), reps);
    }

    private static Suggestion s(String load, int reps, String basis) {
        return new Suggestion(bd(load), reps, basis);
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
