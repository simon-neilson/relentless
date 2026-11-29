package app.relentless.sync;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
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
}
