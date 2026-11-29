package app.relentless.sync;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.sync.OverlapRules.ActiveKcalSource;
import app.relentless.sync.OverlapRules.Basis;
import app.relentless.sync.OverlapRules.Effective;
import app.relentless.sync.seams.DeviceOverride;
import app.relentless.sync.seams.DeviceOverride.Mode;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** The overlap rules of FR-DEV-06, and overrides on top of them (FR-HIST-04). */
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

    @Test
    void deviceStepsReplaceStepsLoggedInChat() {
        assertThat(OverlapRules.steps(8_000, 3_000, null)).isEqualTo(new Effective(8_000.0, Basis.DEVICE));
        assertThat(OverlapRules.steps(null, 3_000, null)).isEqualTo(new Effective(3_000.0, Basis.LOGGED));
        assertThat(OverlapRules.steps(null, null, null)).isEqualTo(new Effective(null, Basis.NONE));
    }

    @Test
    void anOverrideReplacesTopsUpOrExcludesTheDeviceSteps() {
        assertThat(OverlapRules.steps(6_000, null, new DeviceOverride(Mode.REPLACE, 12_000.0, null)))
                .isEqualTo(new Effective(12_000.0, Basis.OVERRIDE));
        // "Add 4,000 steps, the watch was in the golf bag."
        assertThat(OverlapRules.steps(6_000, null, new DeviceOverride(Mode.ADD, 4_000.0, null)))
                .isEqualTo(new Effective(10_000.0, Basis.OVERRIDE));
        // Excluding the device total falls back to what was logged.
        assertThat(OverlapRules.steps(6_000, 2_500, new DeviceOverride(Mode.EXCLUDE, null, null)))
                .isEqualTo(new Effective(2_500.0, Basis.LOGGED));
        assertThat(OverlapRules.steps(6_000, null, new DeviceOverride(Mode.EXCLUDE, null, null)))
                .isEqualTo(new Effective(null, Basis.OVERRIDE));
    }

    @Test
    void theActiveCalorieSourceSettingChoosesOneSourceConsistently() {
        assertThat(OverlapRules.activeKcal(ActiveKcalSource.DEVICE, 450.0, 300.0, null))
                .isEqualTo(new Effective(450.0, Basis.DEVICE));
        assertThat(OverlapRules.activeKcal(ActiveKcalSource.DEVICE, null, 300.0, null))
                .isEqualTo(new Effective(null, Basis.NONE));
        assertThat(OverlapRules.activeKcal(ActiveKcalSource.LOGGED, 450.0, 300.0, null))
                .isEqualTo(new Effective(300.0, Basis.LOGGED));
        assertThat(OverlapRules.activeKcal(ActiveKcalSource.DEVICE_WHEN_AVAILABLE, 450.0, 300.0, null))
                .isEqualTo(new Effective(450.0, Basis.DEVICE));
        assertThat(OverlapRules.activeKcal(ActiveKcalSource.DEVICE_WHEN_AVAILABLE, null, 300.0, null))
                .isEqualTo(new Effective(300.0, Basis.LOGGED));
        assertThat(OverlapRules.activeKcal(
                        ActiveKcalSource.DEVICE_WHEN_AVAILABLE, 450.0, null, new DeviceOverride(Mode.ADD, 100.0, null)))
                .isEqualTo(new Effective(550.0, Basis.OVERRIDE));
    }

    @Test
    void theSettingNamesMapToSources() {
        assertThat(ActiveKcalSource.fromSetting("device")).isEqualTo(ActiveKcalSource.DEVICE);
        assertThat(ActiveKcalSource.fromSetting("logged")).isEqualTo(ActiveKcalSource.LOGGED);
        assertThat(ActiveKcalSource.fromSetting("deviceWhenAvailable"))
                .isEqualTo(ActiveKcalSource.DEVICE_WHEN_AVAILABLE);
    }
}
