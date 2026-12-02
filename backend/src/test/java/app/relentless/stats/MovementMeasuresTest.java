package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class MovementMeasuresTest {

    /** A made-up day: up at 7, moving at 8, 12 and 13, and 17 to 19, the rest quiet. */
    private static final List<Double> DAY = day(8, 12, 13, 17, 18, 19);

    @Test
    void activeHoursAreThoseWithEnoughSteps() {
        assertThat(MovementMeasures.activeHours(DAY, 250, 24)).isEqualTo(6);
        // Today at 12:40: the hours so far, the one under way included.
        assertThat(MovementMeasures.activeHours(DAY, 250, 13)).isEqualTo(2);
        // A higher bar leaves fewer.
        List<Double> light = new ArrayList<>(DAY);
        light.set(12, 300.0);
        assertThat(MovementMeasures.activeHours(light, 500, 24)).isEqualTo(5);
    }

    @Test
    void theLongestStillSpellIsWithinTheWakingHours() {
        // Waking 7 to 22: quiet 9 to 11 (3 hours), 14 to 16 (3), 20 to 21 (2).
        assertThat(MovementMeasures.longestStill(DAY, 250, 7, 22)).isEqualTo(3);
        // Up till 1 am: the evening runs on to midnight.
        assertThat(MovementMeasures.longestStill(DAY, 250, 7, 24)).isEqualTo(4);
        // Today at 10:15, with the hours done so far: 9.
        assertThat(MovementMeasures.longestStill(DAY, 250, 7, 10)).isEqualTo(1);
        // Nothing waking yet.
        assertThat(MovementMeasures.longestStill(DAY, 250, 7, 7)).isNull();
    }

    private static List<Double> day(int... active) {
        List<Double> hours = new ArrayList<>();
        for (int hour = 0; hour < 24; hour++) {
            hours.add(hour == 7 ? 100.0 : 0.0);
        }
        for (int hour : active) {
            hours.set(hour, 800.0);
        }
        return hours;
    }
}
