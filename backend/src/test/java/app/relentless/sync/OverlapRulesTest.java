package app.relentless.sync;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The overlap rules of FR-DEV-06. */
class OverlapRulesTest {

    private static final Instant SIX = Instant.parse("2026-11-28T19:00:00Z");

    private static Instant at(int minutes) {
        return SIX.plus(Duration.ofMinutes(minutes));
    }

    @Test
    void aWatchSessionCoveringMostOfAWorkoutIsTheSameSession() {
        // Workout 0–60, watch 5–70: 55 minutes of the shorter 60 overlap.
        assertThat(OverlapRules.sameSession(at(0), at(60), at(5), at(70))).isTrue();
        // Exactly half of the shorter is enough.
        assertThat(OverlapRules.sameSession(at(0), at(60), at(30), at(120))).isTrue();
    }

    @Test
    void aShortWalkBeforeTheGymIsNotTheWorkout() {
        // Walk 0–20 overlaps the workout 15–75 for 5 of its 20 minutes.
        assertThat(OverlapRules.sameSession(at(0), at(20), at(15), at(75))).isFalse();
        // Touching end to start is no overlap.
        assertThat(OverlapRules.sameSession(at(0), at(60), at(60), at(90))).isFalse();
        assertThat(OverlapRules.sameSession(at(0), at(0), at(0), at(30))).isFalse();
    }

    @Test
    void readingsMatchWithinToleranceAndWindow() {
        Duration window = Duration.ofMinutes(30);

        assertThat(OverlapRules.sameReading(0.2, window, at(0), 101.4, null, at(25), 101.3, null))
                .isTrue();
        assertThat(OverlapRules.sameReading(0.2, window, at(0), 101.4, null, at(0), 101.6, null))
                .isTrue();
        assertThat(OverlapRules.sameReading(0.2, window, at(0), 101.4, null, at(31), 101.4, null))
                .isFalse();
        assertThat(OverlapRules.sameReading(0.2, window, at(0), 101.4, null, at(5), 101.7, null))
                .isFalse();
    }

    @Test
    void bloodPressureNeedsBothNumbersToMatch() {
        Duration window = Duration.ofMinutes(30);

        assertThat(OverlapRules.sameReading(3, window, at(0), 128, 82.0, at(10), 126, 84.0))
                .isTrue();
        assertThat(OverlapRules.sameReading(3, window, at(0), 128, 82.0, at(10), 126, 90.0))
                .isFalse();
        assertThat(OverlapRules.sameReading(3, window, at(0), 128, 82.0, at(10), 128, null))
                .isFalse();
    }

    // --- Readings from several apps (FR-DEV-06, D74) ---

    private static OverlapRules.Reading<String> reading(String key, int minutes, double value, String app) {
        return new OverlapRules.Reading<>(key, at(minutes), value, app);
    }

    @Test
    void theLaterOfTwoAppsReadingsWinsEvenWhenItIsSmaller() {
        Map<String, String> counts = OverlapRules.latestReadingsWin(
                List.of(reading("scale", 0, 82.4, "scale.app"), reading("phone", 20, 81.9, "health.app")));

        assertThat(counts).containsEntry("scale", "phone").containsEntry("phone", "phone");
    }

    @Test
    void readingsMoreThanHalfAnHourApartBothCount() {
        Map<String, String> counts = OverlapRules.latestReadingsWin(
                List.of(reading("morning", 0, 82.4, "scale.app"), reading("later", 31, 81.9, "health.app")));

        assertThat(counts).containsEntry("morning", "morning").containsEntry("later", "later");
    }

    @Test
    void oneAppsReadingsAreAllKept() {
        Map<String, String> counts = OverlapRules.latestReadingsWin(
                List.of(reading("first", 0, 128, "cuff.app"), reading("second", 5, 124, "cuff.app")));

        assertThat(counts).containsEntry("first", "first").containsEntry("second", "second");
    }

    @Test
    void atTheSameMomentTheLargerWins() {
        Map<String, String> counts = OverlapRules.latestReadingsWin(
                List.of(reading("big", 0, 82.4, "scale.app"), reading("small", 0, 81.9, "health.app")));

        assertThat(counts).containsEntry("small", "big").containsEntry("big", "big");
    }

    @Test
    void aChainEndsAtTheReadingThatCounts() {
        // a is beaten by b, b by c: a's place goes to c, though c is 50 minutes after it.
        Map<String, String> counts = OverlapRules.latestReadingsWin(List.of(
                reading("a", 0, 80, "one.app"), reading("b", 25, 81, "two.app"), reading("c", 50, 82, "one.app")));

        assertThat(counts).containsEntry("a", "c").containsEntry("b", "c").containsEntry("c", "c");
    }

    @Test
    void severalReadingsOfOneAppAllLoseToAnotherAppsLaterOne() {
        Map<String, String> counts = OverlapRules.latestReadingsWin(List.of(
                reading("a1", 0, 80, "one.app"), reading("a2", 10, 80.5, "one.app"), reading("b", 20, 81, "two.app")));

        assertThat(counts).containsEntry("a1", "b").containsEntry("a2", "b").containsEntry("b", "b");
    }

    @Test
    void theAnswerDoesNotDependOnTheOrderReadingsArrive() {
        List<OverlapRules.Reading<String>> readings = new ArrayList<>(List.of(
                reading("a", 0, 80, "one.app"),
                reading("b", 12, 79, "two.app"),
                reading("c", 12, 81, "three.app"),
                reading("d", 40, 78, "two.app"),
                reading("e", 95, 77, "one.app"),
                reading("f", 100, 77, null)));
        Map<String, String> first = OverlapRules.latestReadingsWin(readings);
        for (int i = 0; i < 20; i++) {
            Collections.shuffle(readings, new java.util.Random(i));
            assertThat(OverlapRules.latestReadingsWin(readings)).isEqualTo(first);
        }
        // c beats b at the same moment by being larger; d, 28 minutes after c, beats it; e and f are
        // apart from the rest but 5 minutes from each other, so f, the later, wins.
        assertThat(first)
                .containsEntry("a", "d")
                .containsEntry("b", "d")
                .containsEntry("c", "d")
                .containsEntry("d", "d")
                .containsEntry("e", "f")
                .containsEntry("f", "f");
    }

    private static OverlapRules.Session<String> session(String key, int from, int to, String app) {
        return new OverlapRules.Session<>(key, at(from), at(to), app, false);
    }

    @Test
    void ofOverlappingSessionsFromDifferentAppsTheLongerWins() {
        Map<String, String> counts = OverlapRules.longerSessionsWin(
                List.of(session("phone", 0, 30, "phone.app"), session("watch", 5, 50, "watch.app")));

        assertThat(counts).containsEntry("phone", "watch").containsEntry("watch", "watch");
    }

    @Test
    void sessionsFromOneAppOrThatDoNotOverlapAllCount() {
        Map<String, String> counts = OverlapRules.longerSessionsWin(List.of(
                session("a", 0, 30, "watch.app"),
                session("b", 20, 60, "watch.app"),
                session("c", 60, 90, "phone.app")));

        // c starts as b ends: touching isn't overlapping.
        assertThat(counts).containsEntry("a", "a").containsEntry("b", "b").containsEntry("c", "c");
    }

    @Test
    void aFixedSessionKeepsCountingAndBeatsALongerOne() {
        Map<String, String> counts = OverlapRules.longerSessionsWin(List.of(
                new OverlapRules.Session<>("old", at(0), at(20), "phone.app", true),
                session("new", 0, 60, "watch.app")));

        assertThat(counts).containsEntry("old", "old").containsEntry("new", "old");
    }

    @Test
    void theAnswerDoesNotDependOnTheOrderSessionsArrive() {
        List<OverlapRules.Session<String>> sessions = new ArrayList<>(List.of(
                session("a", 0, 30, "one.app"),
                session("b", 10, 70, "two.app"),
                session("c", 60, 80, "one.app"),
                session("d", 75, 85, "three.app"),
                session("e", 200, 230, "one.app"),
                session("f", 200, 230, "two.app")));
        Map<String, String> first = OverlapRules.longerSessionsWin(sessions);
        for (int i = 0; i < 20; i++) {
            Collections.shuffle(sessions, new java.util.Random(i));
            assertThat(OverlapRules.longerSessionsWin(sessions)).isEqualTo(first);
        }
        // b, the longest, beats a and c; d overlaps only c, which lost, and three.app's own: it
        // counts. e and f are as long as each other: the first to start, then the first by key, wins.
        assertThat(first)
                .containsEntry("a", "b")
                .containsEntry("b", "b")
                .containsEntry("c", "b")
                .containsEntry("d", "d")
                .containsEntry("e", "e")
                .containsEntry("f", "e");
    }
}
