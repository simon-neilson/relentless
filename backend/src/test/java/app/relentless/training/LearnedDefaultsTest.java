package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.user.WeightUnit;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Defaults learned from an exercise's own history (FR-TRN-27, SPEC §5.6). Made-up figures. */
class LearnedDefaultsTest {

    private static final UUID USER = UUID.randomUUID();

    @Test
    void theStepIsTheSmallestJumpMadeAtLeastTwice() {
        // A machine with a 7 kg stack step: 59, 66, 66, 73, then next week 66, 73, 73.
        assertThat(LearnedDefaults.step(loads("59", "66", "66", "73", "66", "73", "73"), 2))
                .isEqualByComparingTo("7");
        // Dumbbells by 2.5. A one-off 23.5 (a typo, put right) would make two 1 kg jumps, but a
        // weight used only once is left out.
        assertThat(LearnedDefaults.step(loads("22.5", "22.5", "23.5", "22.5", "25", "25", "22.5", "25"), 2))
                .isEqualByComparingTo("2.5");
        // A big drop (a deload) never beats the small step you keep making.
        assertThat(LearnedDefaults.step(
                        loads("100", "102.5", "102.5", "105", "105", "80", "80", "82.5", "82.5", "100", "102.5"), 2))
                .isEqualByComparingTo("2.5");
    }

    @Test
    void tooLittleHistoryLearnsNoStep() {
        assertThat(LearnedDefaults.step(loads(), 2)).isNull();
        assertThat(LearnedDefaults.step(loads("60", "60", "60"), 2)).isNull();
        assertThat(LearnedDefaults.step(loads("60", "65"), 2)).isNull();
        // Seen once is enough when the setting says so.
        assertThat(LearnedDefaults.step(loads("60", "65"), 1)).isEqualByComparingTo("5");
    }

    @Test
    void theStepComesFromWorkingSetsAcrossSessions() {
        // Warm-ups and drop sets are left out: counting the 41 kg drop sets would make the step 1.5.
        // The jump from one session to the next counts.
        List<SetEntry> session = List.of(
                set(1, SetKind.WARMUP, "20", null),
                set(2, SetKind.WORKING, "40", 120),
                set(3, SetKind.WORKING, "42.5", 150),
                set(4, SetKind.DROP, "41", null));
        LearnedDefaults.Learned learned = LearnedDefaults.from(List.of(session, session), 2);
        assertThat(learned.step()).isEqualByComparingTo("2.5");
    }

    @Test
    void setsFollowTheLatestOccurrence() {
        List<SetEntry> older = List.of(working(1, "40"), working(2, "40"), working(3, "40"), working(4, "40"));
        List<SetEntry> latest = List.of(working(1, "42.5"), working(2, "42.5"), working(3, "42.5"));
        assertThat(LearnedDefaults.from(List.of(older, latest), 2).sets()).isEqualTo(3);
        assertThat(LearnedDefaults.from(List.of(latest, older), 2).sets()).isEqualTo(4);
        assertThat(LearnedDefaults.from(List.of(), 2)).isEqualTo(LearnedDefaults.Learned.NONE);
    }

    @Test
    void setOneRestsForThePlanAndEachLaterSetCopiesTheOneBefore() {
        // Planned 150 s in the block. Set 1 was left at 90 s; sets 2 and 3 aren't done yet.
        int planned = 150;
        int one = WorkoutOverview.restAfter(90, planned);
        int two = WorkoutOverview.restAfter(null, one);
        int three = WorkoutOverview.restAfter(null, two);
        assertThat(one).isEqualTo(90);
        assertThat(two).isEqualTo(90);
        assertThat(three).isEqualTo(90);
        // Nothing recorded yet: set 1 takes the block's rest, and the rest follow it.
        assertThat(WorkoutOverview.restAfter(null, planned)).isEqualTo(150);
        // Set 2 changed to 120 s: set 3 follows it.
        assertThat(WorkoutOverview.restAfter(null, WorkoutOverview.restAfter(120, one)))
                .isEqualTo(120);
    }

    @Test
    void setsFallBackToTheTemplate() {
        List<SetEntry> imported = List.of(working(1, "40"), working(2, "40"));
        LearnedDefaults.Learned learned = LearnedDefaults.from(List.of(imported), 2);
        assertThat(LearnedDefaults.plannedSets(4, learned)).isEqualTo(2);
        assertThat(LearnedDefaults.plannedSets(4, null)).isEqualTo(4);
        assertThat(LearnedDefaults.plannedSets(4, LearnedDefaults.Learned.NONE)).isEqualTo(4);
    }

    private static List<BigDecimal> loads(String... values) {
        List<BigDecimal> out = new ArrayList<>();
        for (String v : values) {
            out.add(new BigDecimal(v));
        }
        return out;
    }

    @Test
    void aStepInPoundsIsLearnedFromTheSetsTypedInPounds() {
        // A stack in pounds, 10 lb a plate; the kg sets from another gym don't count (FR-TRN-49).
        List<SetEntry> lb = List.of(
                set(1, SetKind.WORKING, "140", null, WeightUnit.LB),
                set(2, SetKind.WORKING, "150", null, WeightUnit.LB),
                set(3, SetKind.WORKING, "140", null, WeightUnit.LB));
        List<SetEntry> kg = List.of(
                set(1, SetKind.WORKING, "60", null, WeightUnit.KG),
                set(2, SetKind.WORKING, "61", null, WeightUnit.KG),
                set(3, SetKind.WORKING, "60", null, WeightUnit.KG),
                set(4, SetKind.WORKING, "61", null, WeightUnit.KG));

        LearnedDefaults.Learned learned = LearnedDefaults.from(List.of(kg, lb, lb), 2, WeightUnit.LB);

        assertThat(learned.step()).isEqualByComparingTo("10");
        assertThat(LearnedDefaults.from(List.of(kg, lb, lb), 2, WeightUnit.KG).step())
                .isEqualByComparingTo("1");
    }

    private static SetEntry working(int setNo, String load) {
        return set(setNo, SetKind.WORKING, load, null);
    }

    private static SetEntry set(int setNo, SetKind kind, String load, Integer rest) {
        return set(setNo, kind, load, rest, WeightUnit.KG);
    }

    private static SetEntry set(int setNo, SetKind kind, String load, Integer rest, WeightUnit unit) {
        SetEntry s = new SetEntry(UUID.randomUUID(), USER, UUID.randomUUID());
        WorkoutExercise we = new WorkoutExercise(UUID.randomUUID(), USER, UUID.randomUUID());
        we.set(0, UUID.randomUUID(), null, 3, 6, 10, 90, false);
        s.placeIn(we, setNo);
        s.record(
                kind,
                new BigDecimal(load),
                unit,
                unit.toKg(new BigDecimal(load)),
                null,
                WeightRule.AS_SHOWN,
                8,
                null,
                Instant.parse("2026-11-01T00:00:00Z"),
                rest,
                "");
        return s;
    }
}
