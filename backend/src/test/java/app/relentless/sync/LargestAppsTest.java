package app.relentless.sync;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.sync.SyncApi.AppDayTotals;
import app.relentless.sync.SyncApi.DeviceDayTotals;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A day's totals from several apps: the largest of each type counts (FR-DEV-06, D74). Made-up figures. */
class LargestAppsTest {

    private static final LocalDate DAY = LocalDate.parse("2026-11-28");
    private static final Instant AS_OF = Instant.parse("2026-11-28T12:00:00Z");

    private static AppDayTotals app(String origin, Integer steps, Double totalKcal, Double distanceM) {
        return new AppDayTotals(
                origin,
                steps,
                steps == null ? null : Collections.nCopies(24, steps / 24),
                totalKcal,
                null,
                distanceM,
                null);
    }

    private static DeviceDayTotals day(AppDayTotals... apps) {
        return new DeviceDayTotals(DAY, AS_OF, null, null, null, null, null, null, null, List.of(apps));
    }

    @Test
    void eachTypeComesFromTheAppWithTheLargestTotalAndAppsAreNeverAddedUp() {
        DeviceDayTotals chosen = LargestApps.choose(day(
                app("com.example.watch", 9_600, 2_400.0, 6_100.0),
                app("com.example.phone", 7_200, 2_650.0, null),
                // Apple Health's own total across apps is one more app among them.
                app("com.apple.Health", 9_400, null, 6_300.0)));

        assertThat(chosen.steps()).isEqualTo(9_600);
        assertThat(chosen.stepsByHour()).containsOnly(400);
        assertThat(chosen.totalKcal()).isEqualTo(2_650.0);
        assertThat(chosen.distanceM()).isEqualTo(6_300.0);
        assertThat(chosen.activeKcal()).isNull();
        assertThat(chosen.dataOrigins()).containsExactly("com.apple.Health", "com.example.phone", "com.example.watch");
        assertThat(chosen.apps()).isNull();
    }

    @Test
    void whatRelentlessWroteNeverCounts() {
        DeviceDayTotals chosen = LargestApps.choose(
                day(app("app.relentless", 20_000, null, null), app("com.example.watch", 8_000, null, null)));

        assertThat(chosen.steps()).isEqualTo(8_000);
        assertThat(chosen.dataOrigins()).containsExactly("com.example.watch");

        DeviceDayTotals ownOnly = LargestApps.choose(day(app("app.relentless", 20_000, null, null)));
        assertThat(ownOnly.steps()).isNull();
        assertThat(OwnRecords.allOwn(ownOnly.dataOrigins())).isTrue();
    }

    @Test
    void aTieGoesToTheFirstAppByNameWhateverTheOrderSent() {
        AppDayTotals a = app("com.example.a", 5_000, null, null);
        AppDayTotals b = new AppDayTotals("com.example.b", 5_000, Collections.nCopies(24, 1), null, null, null, null);

        assertThat(LargestApps.choose(day(b, a)).stepsByHour()).containsOnly(208);
        assertThat(LargestApps.choose(day(a, b)).stepsByHour()).containsOnly(208);
    }

    @Test
    void totalsAlreadyChosenOnThePhoneArriveAsSent() {
        DeviceDayTotals sent =
                new DeviceDayTotals(DAY, AS_OF, 9_000, null, 2_500.0, null, null, null, List.of("com.example.watch"));

        assertThat(LargestApps.choose(sent)).isSameAs(sent);
    }
}
