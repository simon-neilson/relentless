package app.relentless.sync;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.sync.seams.ActiveKcalMethod;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Combining two hubs' days (FR-DEV-12): each figure the larger, never a sum. Made-up figures. */
class HubDayTest {

    private static final Instant EARLY = Instant.parse("2026-12-02T10:00:00Z");
    private static final Instant LATE = Instant.parse("2026-12-02T12:00:00Z");

    @Test
    void eachFigureIsTheLargerOfTheHubs() {
        HubDay android = new HubDay(
                9_000, hours(375), 2_500.0, 500.0, ActiveKcalMethod.TOTAL_MINUS_BMR_RECORD, 6_000.0, null, LATE, "a");
        HubDay iphone =
                new HubDay(7_200, hours(300), 2_900.0, 700.0, ActiveKcalMethod.RECORDS, 5_000.0, 12.0, EARLY, "b,a");

        HubDay day = HubDay.combine(List.of(android, iphone));

        assertThat(day.steps()).isEqualTo(9_000);
        assertThat(day.stepsByHour()).isEqualTo(hours(375));
        assertThat(day.totalKcal()).isEqualTo(2_900.0);
        assertThat(day.activeKcal()).isEqualTo(700.0);
        assertThat(day.activeMethod()).isEqualTo(ActiveKcalMethod.RECORDS);
        assertThat(day.distanceM()).isEqualTo(6_000.0);
        assertThat(day.floors()).isEqualTo(12.0);
        assertThat(day.asOf()).isEqualTo(LATE);
        assertThat(day.origins()).isEqualTo("a,b");
    }

    @Test
    void oneHubIsThatHubsDay() {
        HubDay only = new HubDay(9_000, hours(375), null, null, ActiveKcalMethod.UNKNOWN, null, null, LATE, null);

        assertThat(HubDay.combine(List.of(only))).isSameAs(only);
        assertThatThrownBy(() -> HubDay.combine(List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aHubWithNothingForTheDayIsLeftOut() {
        HubDay empty = new HubDay(null, null, null, null, ActiveKcalMethod.UNKNOWN, null, null, LATE, null);
        HubDay some = new HubDay(10, null, null, null, ActiveKcalMethod.UNKNOWN, null, null, LATE, null);

        assertThat(HubDay.present(java.util.Arrays.asList(empty, null, some))).containsExactly(some);
    }

    private static List<Integer> hours(int each) {
        return Collections.nCopies(24, each);
    }
}
