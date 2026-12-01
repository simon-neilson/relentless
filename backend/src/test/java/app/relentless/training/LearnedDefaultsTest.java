package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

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
    void restIsTheNewestRecordedForEachSet() {
        List<SetEntry> older = List.of(
                set(1, SetKind.WORKING, "40", 90),
                set(2, SetKind.WORKING, "40", 120),
                set(3, SetKind.WORKING, "40", 180));
        // The latest was imported: no rests recorded, except after set 1.
        List<SetEntry> latest = List.of(
                set(1, SetKind.WORKING, "40", 105),
                set(2, SetKind.WORKING, "40", null),
                set(3, SetKind.WORKING, "40", null));
        LearnedDefaults.Learned learned = LearnedDefaults.from(List.of(older, latest), 2);
        assertThat(learned.restAfter(1)).isEqualTo(105);
        assertThat(learned.restAfter(2)).isEqualTo(120);
        assertThat(learned.restAfter(3)).isEqualTo(180);
        // A set never done before takes the rest after the nearest set before it.
        assertThat(learned.restAfter(5)).isEqualTo(180);
    }

    @Test
    void restFallsBackToTheExercise() {
        List<SetEntry> imported = List.of(working(1, "40"), working(2, "40"));
        LearnedDefaults.Learned learned = LearnedDefaults.from(List.of(imported), 2);
        assertThat(WorkoutService.restAfter(learned, 1, 90)).isEqualTo(90);
        assertThat(WorkoutService.restAfter(null, 1, 75)).isEqualTo(75);
        assertThat(WorkoutService.plannedSets(4, learned)).isEqualTo(2);
        assertThat(WorkoutService.plannedSets(4, null)).isEqualTo(4);
        assertThat(WorkoutService.plannedSets(4, LearnedDefaults.Learned.NONE)).isEqualTo(4);
    }

    @Test
    void aChangedPlannedRestBeatsTheRestLearnedUnderTheOldOne() {
        // Last time planned 150 s after every set; you shortened set 2's rest to 120 s.
        SetEntry first = set(1, SetKind.WORKING, "40", 150);
        SetEntry second = set(2, SetKind.WORKING, "40", 120);
        LearnedDefaults.Learned learned = LearnedDefaults.from(
                List.of(List.of(first, second)),
                2,
                java.util.Map.of(first.getWorkoutExerciseId(), 150, second.getWorkoutExerciseId(), 150));
        // The plan is still 150: what you used last time.
        assertThat(WorkoutService.restAfter(learned, 1, 150)).isEqualTo(150);
        assertThat(WorkoutService.restAfter(learned, 2, 150)).isEqualTo(120);
        assertThat(WorkoutService.restAfter(learned, 3, 150)).isEqualTo(120);
        // The block now says 90: the change wins over rests learned under 150.
        assertThat(WorkoutService.restAfter(learned, 1, 90)).isEqualTo(90);
        assertThat(WorkoutService.restAfter(learned, 2, 90)).isEqualTo(90);
        // With the plan unknown, the learned rest still counts.
        LearnedDefaults.Learned unknown = LearnedDefaults.from(List.of(List.of(first, second)), 2);
        assertThat(WorkoutService.restAfter(unknown, 2, 90)).isEqualTo(120);
    }

    private static List<BigDecimal> loads(String... values) {
        List<BigDecimal> out = new ArrayList<>();
        for (String v : values) {
            out.add(new BigDecimal(v));
        }
        return out;
    }

    private static SetEntry working(int setNo, String load) {
        return set(setNo, SetKind.WORKING, load, null);
    }

    private static SetEntry set(int setNo, SetKind kind, String load, Integer rest) {
        SetEntry s = new SetEntry(UUID.randomUUID(), USER, UUID.randomUUID());
        WorkoutExercise we = new WorkoutExercise(UUID.randomUUID(), USER, UUID.randomUUID());
        we.set(0, UUID.randomUUID(), null, 3, 6, 10, 90, false);
        s.placeIn(we, setNo);
        s.record(
                kind,
                new BigDecimal(load),
                new BigDecimal(load),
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
