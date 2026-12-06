package app.relentless.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.sync.HealthConnectTypes;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

/** The source map file (SPEC FR-MET-01). */
class MetricSourceMapTest {

    private final HealthConnectTypes types = new HealthConnectTypes();
    private final MetricSourceMap map = new MetricSourceMap(types);

    @Test
    void keyMetricsAreInTheirOrder() {
        assertThat(map.keyMetrics())
                .containsExactly(
                        "activity.steps",
                        "sleep.duration",
                        "heart.resting",
                        "heart.avg",
                        "measurement.weight",
                        "workouts.count");
    }

    @Test
    void everyEntrySaysWhereItsFiguresComeFrom() {
        // The coach's "Where the figures come from" shows this line (FR-COACH-06).
        assertThat(map.all())
                .allSatisfy(
                        source -> assertThat(source.about()).as(source.match()).isNotBlank());
    }

    @Test
    void anExactEntryWinsOverItsFamily() {
        assertThat(map.sourceOf("sleep.duration").key()).isEqualTo(2);
        assertThat(map.sourceOf("sleep.deep").devices()).containsExactly("sleep");
        assertThat(map.sourceOf("sleep.deep").key()).isNull();
    }

    @Test
    void aMeasurementIsFedByTheDeviceTypeWithItsKey() {
        assertThat(map.sourceOf("measurement.body_fat_pct").devices()).containsExactly("bodyFat");
        assertThat(map.sourceOf("measurement.body_fat_pct").logged()).isTrue();
        assertThat(map.sourceOf("measurement.chest").devices()).isEmpty();
    }

    @Test
    void aTrendIsFedAsItsMeasurement() {
        assertThat(map.sourceOf("weight.trend").match()).isEqualTo("measurement.weight");
        assertThat(map.sourceOf("measurement.waist.trend").match()).isEqualTo("measurement.waist");
    }

    @Test
    void countsOfWhatWasDoneAreAlwaysComingIn() {
        assertThat(map.sourceOf("sessions.study.count").always()).isTrue();
        assertThat(map.sourceOf("training.volume").always()).isTrue();
    }

    @Test
    void foodFollowsItsGroup() {
        assertThat(map.sourceOf("intake.protein").group()).isEqualTo("food");
        assertThat(map.group("food").orElseThrow().probe()).isEqualTo("intake.kcal");
    }

    @Test
    void anUnknownDeviceTypeStopsTheAppStarting() {
        assertThatThrownBy(() -> load("""
                version: 1
                metrics:
                  - match: sleep.duration
                    devices: [notAType]
                """))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("notAType");
    }

    @Test
    void anEntryNeedsSomethingToFeedIt() {
        assertThatThrownBy(() -> load("""
                version: 1
                metrics:
                  - match: sleep.duration
                """))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("needs devices");
    }

    private MetricSourceMap load(String yaml) {
        return new MetricSourceMap(new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8)), types);
    }
}
