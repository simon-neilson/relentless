package app.relentless.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import tools.jackson.databind.node.JsonNodeFactory;

class SettingsCatalogTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final SettingsCatalog catalog = new SettingsCatalog();

    @Test
    void loadsTheDefaultsFromTheVersionedYamlFile() {
        assertThat(catalog.version()).isPositive();
        assertThat(catalog.find("day.cutoffHour")).hasValueSatisfying(setting -> {
            assertThat(setting.type()).isEqualTo(SettingType.INTEGER);
            assertThat(setting.defaultValue().intValue()).isEqualTo(3);
        });
        assertThat(catalog.find("trend.weightAlpha")
                        .orElseThrow()
                        .defaultValue()
                        .doubleValue())
                .isEqualTo(0.1);
        assertThat(catalog.find("bmr.startKcal").orElseThrow().defaultValue().isNull())
                .isTrue();
        assertThat(catalog.find("no.such.setting")).isEmpty();
    }

    @Test
    void coversEveryEngineSettingInAppendixB() {
        assertThat(catalog.all())
                .extracting(SettingDefinition::key)
                .contains(
                        "day.cutoffHour",
                        "trend.weightAlpha",
                        "trend.method",
                        "trend.windowDays",
                        "trend.restartGapDays",
                        "trend.restartReadings",
                        "trend.restartPct",
                        "bmr.method",
                        "bmr.windowDays",
                        "bmr.kcalPerKg",
                        "bmr.minCoverage",
                        "bmr.weightEstimated",
                        "bmr.weightReconstructed",
                        "bmr.smoothingBeta",
                        "bmr.startKcal",
                        "bmr.priorFactor",
                        "bmr.bandLow",
                        "bmr.bandHigh",
                        "bmr.holdToBand",
                        "energy.smoothingDays",
                        "training.e1rmMaxReps",
                        "gaps.promptWindowDays",
                        "interview.followUpBudget",
                        "undo.seconds",
                        "ai.monthlyBudgetAud",
                        "sync.backgroundIntervalMinutes",
                        "sync.historyDays",
                        "sync.hrRawRetentionDays",
                        "sync.measurementMergeMinutes",
                        "activity.activeKcalSource",
                        "activity.kcalPerStepPerKg",
                        "activity.kcalPerKmPerKg",
                        "ai.skipExactRepeats",
                        "voice.autoSend",
                        "voice.pauseMs");
    }

    @Test
    void checksValuesAgainstTheirDefinition() {
        SettingDefinition cutoff = catalog.find("day.cutoffHour").orElseThrow();
        assertThat(cutoff.problemWith(NODES.numberNode(4))).isEmpty();
        assertThat(cutoff.problemWith(NODES.numberNode(13))).hasValue("must be at most 12");
        assertThat(cutoff.problemWith(NODES.numberNode(2.5))).hasValue("must be a whole number");
        assertThat(cutoff.problemWith(NODES.stringNode("4"))).hasValue("must be a whole number");
        assertThat(cutoff.problemWith(NODES.nullNode())).hasValue("can't be empty");

        SettingDefinition method = catalog.find("trend.method").orElseThrow();
        assertThat(method.problemWith(NODES.stringNode("rollingMean"))).isEmpty();
        assertThat(method.problemWith(NODES.stringNode("median"))).isPresent();

        assertThat(catalog.find("bmr.startKcal").orElseThrow().problemWith(NODES.nullNode()))
                .isEmpty();
        assertThat(catalog.find("voice.autoSend").orElseThrow().problemWith(NODES.booleanNode(false)))
                .isEmpty();
    }

    @Test
    void refusesToStartWithAnInvalidDefault() {
        String yaml = """
                version: 1
                settings:
                  - key: broken
                    title: Broken
                    category: help
                    type: integer
                    default: 99
                    max: 10
                """;

        assertThatThrownBy(() -> new SettingsCatalog(new ByteArrayResource(yaml.getBytes())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("broken");
    }

    @Test
    void everySettingCanBeFoundAndPlaced() {
        assertThat(catalog.all()).allSatisfy(setting -> {
            assertThat(setting.title()).as(setting.key()).isNotBlank();
            assertThat(setting.category()).as(setting.key()).isNotNull();
        });
        SettingDefinition lock = catalog.find("appLock.enabled").orElseThrow();
        assertThat(lock.level()).isEqualTo(SettingLevel.EVERYDAY);
        assertThat(lock.category()).isEqualTo(SettingCategory.PRIVACY);
        assertThat(lock.clients()).containsExactly(SettingClient.PHONE);
        assertThat(lock.home()).isEqualTo("appLock");
        SettingDefinition alpha = catalog.find("trend.weightAlpha").orElseThrow();
        assertThat(alpha.level()).isEqualTo(SettingLevel.ADVANCED);
        assertThat(alpha.clients()).containsExactly(SettingClient.PHONE, SettingClient.WEB);
        assertThat(alpha.home()).isNull();
    }

    @Test
    void refusesASettingWithoutATitle() {
        String yaml = """
                version: 1
                settings:
                  - {key: nameless, category: help, type: boolean, default: true}
                """;

        assertThatThrownBy(() -> new SettingsCatalog(new ByteArrayResource(yaml.getBytes())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("nameless");
    }

    @Test
    void refusesDuplicateKeys() {
        String yaml = """
                version: 1
                settings:
                  - {key: twice, title: Twice, category: help, type: boolean, default: true}
                  - {key: twice, title: Twice, category: help, type: boolean, default: false}
                """;

        assertThatThrownBy(() -> new SettingsCatalog(new ByteArrayResource(yaml.getBytes())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Duplicate");
    }
}
