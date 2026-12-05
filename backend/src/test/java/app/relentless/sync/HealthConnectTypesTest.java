package app.relentless.sync;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

/** The data-type registry file (FR-DEV-02). */
class HealthConnectTypesTest {

    @Test
    void theDefaultsAreTheSpecsTable() {
        HealthConnectTypes types = new HealthConnectTypes();

        assertThat(types.all())
                .extracting(type -> type.key() + " " + type.defaultState())
                .containsExactly(
                        "steps ENABLED",
                        "exercise ENABLED",
                        "totalCalories ENABLED",
                        "activeCalories IF_SHARED",
                        "distance ENABLED",
                        "floors IF_SHARED",
                        "heartRate ENABLED",
                        "restingHeartRate ENABLED",
                        "heartRateVariability IF_SHARED",
                        "heartRateVariabilitySdnn IF_SHARED",
                        "bloodPressure ENABLED",
                        "oxygenSaturation ENABLED",
                        "sleep ENABLED",
                        "weight ENABLED",
                        "bodyFat ENABLED",
                        "basalMetabolicRate ENABLED",
                        "leanMass IF_SHARED",
                        "waist IF_SHARED",
                        "respiratoryRate DISABLED",
                        "bodyTemperature DISABLED",
                        "vo2Max DISABLED",
                        "bloodGlucose DISABLED",
                        "hydration DISABLED",
                        "nutrition DISABLED");
        DataType nutrition = types.find("nutrition").orElseThrow();
        assertThat(nutrition.importable()).isFalse();
        assertThat(nutrition.claudeSees()).isFalse();
        DataType weight = types.find("weight").orElseThrow();
        assertThat(weight.storedAs()).isEqualTo(StoredAs.MEASUREMENT);
        assertThat(weight.measurementType()).isEqualTo("weight");
        assertThat(weight.mergeTolerance()).isEqualTo(0.2);
        assertThat(types.find("steps").orElseThrow().storedAs()).isEqualTo(StoredAs.DAILY_ACTIVITY);
        assertThat(types.forMeasurementType("blood_pressure").orElseThrow().key())
                .isEqualTo("bloodPressure");
    }

    @Test
    void eachHubReadsTheTypesItHas() {
        HealthConnectTypes types = new HealthConnectTypes();

        assertThat(types.readBy(Hub.HEALTH_CONNECT))
                .extracting(DataType::key)
                .contains("heartRateVariability")
                .doesNotContain("heartRateVariabilitySdnn", "waist");
        assertThat(types.readBy(Hub.APPLE_HEALTH))
                .extracting(DataType::key)
                .contains("steps", "sleep", "heartRateVariabilitySdnn", "waist")
                .doesNotContain("heartRateVariability");
        DataType sdnn = types.find("heartRateVariabilitySdnn").orElseThrow();
        assertThat(sdnn.measurementType())
                .as("SDNN is never merged or compared with RMSSD (FR-DEV-11)")
                .isEqualTo("hrv_sdnn");
    }

    @Test
    void aTypeNeedsAtLeastOneHub() {
        assertThatThrownBy(() -> load("""
                        version: 1
                        types:
                          - {key: steps, storedAs: dailyActivity, aggregation: sum, default: enabled,
                             claudeSees: true}
                        """)).hasMessageContaining("Apple Health type, or both");
    }

    @Test
    void aBadEntryStopsTheAppStarting() {
        assertThatThrownBy(() -> load("""
                        version: 1
                        types:
                          - {key: steps, record: StepsRecord, storedAs: dailyActivity, aggregation: sum,
                             default: enabled, claudeSees: true, measurementType: steps}
                        """)).hasMessageContaining("can't have a measurementType");
        assertThatThrownBy(() -> load("""
                        version: 1
                        types:
                          - {key: steps, record: StepsRecord, storedAs: everywhere, aggregation: sum,
                             default: enabled, claudeSees: true}
                        """)).hasMessageContaining("storedAs 'everywhere' isn't known");
        assertThatThrownBy(() -> load("""
                        version: 1
                        types:
                          - {key: food, record: NutritionRecord, storedAs: notImported, aggregation: none,
                             default: enabled, claudeSees: false}
                        """)).hasMessageContaining("must be disabled");
        assertThatThrownBy(() -> load("""
                        version: 1
                        types:
                          - {key: weight, record: WeightRecord, storedAs: measurement, measurementType: weight,
                             aggregation: latest, default: enabled, claudeSees: true}
                          - {key: weight, record: WeightRecord, storedAs: measurement, measurementType: mass,
                             aggregation: latest, default: enabled, claudeSees: true}
                        """)).hasMessageContaining("there twice");
    }

    private static HealthConnectTypes load(String yaml) {
        return new HealthConnectTypes(new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8)));
    }
}
