package app.relentless.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.metrics.MetricStateRules.Decision;
import app.relentless.metrics.MetricStatesApi.FeedingType;
import app.relentless.metrics.MetricStatesApi.MetricAvailability;
import app.relentless.metrics.MetricStatesApi.MetricCause;
import app.relentless.sync.SyncApi.TypeHealth;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** How a metric's state is worked out from its data (SPEC FR-MET-02). Made-up dates only. */
class MetricStateRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 20);
    private static final int GONE = 14;

    private static List<LocalDate> daily(LocalDate last, int days) {
        List<LocalDate> out = new ArrayList<>();
        for (int i = days - 1; i >= 0; i--) {
            out.add(last.minusDays(i));
        }
        return out;
    }

    private static List<FeedingType> device(TypeHealth health) {
        return List.of(new FeedingType("sleep", health, false, null));
    }

    @Test
    void dataArrivingAsUsualIsComingIn() {
        Decision d =
                MetricStateRules.fed(TODAY, daily(TODAY, 30), device(TypeHealth.OK), null, false, TODAY, null, GONE);

        assertThat(d.state()).isEqualTo(MetricAvailability.COMING_IN);
        assertThat(d.cause()).isNull();
    }

    @Test
    void aDailyMetricIsLateAfterThreeUsualGaps() {
        LocalDate last = TODAY.minusDays(4);
        Decision d =
                MetricStateRules.fed(TODAY, daily(last, 30), device(TypeHealth.STALE), null, false, TODAY, null, GONE);

        assertThat(d.state()).isEqualTo(MetricAvailability.LATE);
        assertThat(d.cause()).isEqualTo(MetricCause.STOPPED);
        assertThat(d.lateOn()).isEqualTo(last.plusDays(4));
        assertThat(d.hiddenOn()).isEqualTo(last.plusDays(4 + GONE));
    }

    @Test
    void lateWhenThePhoneHasNotSynced() {
        LocalDate last = TODAY.minusDays(5);
        Decision d =
                MetricStateRules.fed(TODAY, daily(last, 30), device(TypeHealth.STALE), null, false, last, null, GONE);

        assertThat(d.cause()).isEqualTo(MetricCause.PHONE_NOT_SYNCED);
    }

    @Test
    void lateTooLongHasNoSource() {
        LocalDate last = TODAY.minusDays(3 + GONE + 1);
        Decision d =
                MetricStateRules.fed(TODAY, daily(last, 30), device(TypeHealth.STALE), null, false, TODAY, null, GONE);

        assertThat(d.state()).isEqualTo(MetricAvailability.NO_SOURCE);
        assertThat(d.cause()).isEqualTo(MetricCause.GONE);
    }

    @Test
    void neverAnyDataHasNoSource() {
        Decision d = MetricStateRules.fed(TODAY, List.of(), device(TypeHealth.NO_DATA), null, false, TODAY, null, GONE);

        assertThat(d.state()).isEqualTo(MetricAvailability.NO_SOURCE);
        assertThat(d.cause()).isEqualTo(MetricCause.NEVER);
    }

    @Test
    void switchedOffHasNoSourceEvenWithRecentData() {
        Decision d =
                MetricStateRules.fed(TODAY, daily(TODAY, 30), device(TypeHealth.OFF), null, false, TODAY, null, GONE);

        assertThat(d.state()).isEqualTo(MetricAvailability.NO_SOURCE);
        assertThat(d.cause()).isEqualTo(MetricCause.SWITCHED_OFF);
    }

    @Test
    void aWeeklyLoggedMetricIsLateAfterAboutThreeWeeks() {
        List<LocalDate> weekly = new ArrayList<>();
        LocalDate last = TODAY.minusDays(20);
        for (int i = 6; i >= 0; i--) {
            weekly.add(last.minusWeeks(i));
        }
        Decision soon = MetricStateRules.fed(TODAY, weekly, List.of(), null, true, null, null, GONE);
        Decision later = MetricStateRules.fed(TODAY.plusDays(2), weekly, List.of(), null, true, null, null, GONE);

        assertThat(soon.state()).isEqualTo(MetricAvailability.COMING_IN);
        assertThat(later.state()).isEqualTo(MetricAvailability.LATE);
        assertThat(later.cause()).isEqualTo(MetricCause.NOT_LOGGED);
    }

    @Test
    void aFewReadingsWaitTheGoneDaysBeforeLate() {
        LocalDate last = TODAY.minusDays(GONE);
        Decision d = MetricStateRules.fed(TODAY, List.of(last), List.of(), null, true, null, null, GONE);

        assertThat(d.state()).isEqualTo(MetricAvailability.COMING_IN);
        assertThat(d.lateOn()).isEqualTo(last.plusDays(GONE + 1L));
    }

    @Test
    void theRegistrysStaleHoursWin() {
        assertThat(MetricStateRules.quietDays(daily(TODAY, 30), 36, GONE)).isEqualTo(2);
    }

    @Test
    void ignoredUntilNewerDataArrives() {
        LocalDate last = TODAY.minusDays(5);
        Decision ignored =
                MetricStateRules.fed(TODAY, daily(last, 30), device(TypeHealth.STALE), null, false, TODAY, last, GONE);
        Decision back =
                MetricStateRules.fed(TODAY, daily(TODAY, 30), device(TypeHealth.OK), null, false, TODAY, last, GONE);

        assertThat(ignored.state()).isEqualTo(MetricAvailability.IGNORED);
        assertThat(back.state()).isEqualTo(MetricAvailability.COMING_IN);
    }

    @Test
    void anIgnoredDeviceTypeHidesALateMetric() {
        Decision d = MetricStateRules.fed(
                TODAY,
                daily(TODAY.minusDays(6), 30),
                List.of(new FeedingType("sleep", TypeHealth.STALE, true, null)),
                null,
                false,
                TODAY,
                null,
                GONE);

        assertThat(d.state()).isEqualTo(MetricAvailability.IGNORED);
    }

    @Test
    void aFailedReadIsLate() {
        Decision d =
                MetricStateRules.fed(TODAY, daily(TODAY, 30), device(TypeHealth.ERROR), null, false, TODAY, null, GONE);

        assertThat(d.state()).isEqualTo(MetricAvailability.LATE);
        assertThat(d.cause()).isEqualTo(MetricCause.READ_FAILED);
    }

    @Test
    void aTypeHealthConnectWontLetUsReadIsNotAllowed() {
        List<FeedingType> refused = List.of(new FeedingType("sleep", TypeHealth.ERROR, false, "not_permitted"));

        Decision never = MetricStateRules.fed(TODAY, List.of(), refused, null, false, TODAY, null, GONE);
        Decision stopped =
                MetricStateRules.fed(TODAY, daily(TODAY.minusDays(5), 30), refused, null, false, TODAY, null, GONE);

        assertThat(never.state()).isEqualTo(MetricAvailability.NO_SOURCE);
        assertThat(never.cause()).isEqualTo(MetricCause.NOT_ALLOWED);
        assertThat(stopped.state()).isEqualTo(MetricAvailability.LATE);
        assertThat(stopped.cause()).isEqualTo(MetricCause.NOT_ALLOWED);
    }

    @Test
    void figuresWorkedOutFromOthersCombine() {
        List<MetricAvailability> mixed = List.of(MetricAvailability.COMING_IN, MetricAvailability.LATE);

        assertThat(MetricStateRules.combine(mixed, false)).isEqualTo(MetricAvailability.LATE);
        assertThat(MetricStateRules.combine(mixed, true)).isEqualTo(MetricAvailability.COMING_IN);
    }
}
