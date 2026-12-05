package app.relentless.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.settings.SettingsCatalog;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EngineParamsTest {

    @Test
    void readsEveryEngineSettingFromTheDefaultsFile() {
        EngineParams params = TestParams.defaults();

        assertThat(params.asSettings()).containsExactlyEntriesOf(TestParams.defaultValues());
        assertThat(params.trendMethod()).isEqualTo("ewma");
        assertThat(params.bmrWindowDays()).isEqualTo(28);
        assertThat(params.bmrStartKcal()).isNull();
        assertThat(params.activeKcalSource()).isEqualTo(ActiveKcalSource.ADDED);
        assertThat(params.kcalPerStepPerKg()).isEqualTo(0.00038);
        assertThat(params.kcalPerKmPerKg()).isEqualTo(0.5);
    }

    @Test
    void aMissingSettingIsAnError() {
        Map<String, Object> values = new HashMap<>(TestParams.defaultValues());
        values.remove("bmr.kcalPerKg");

        assertThatThrownBy(() -> EngineParams.from(values)).hasMessageContaining("bmr.kcalPerKg");
    }

    @Test
    void withChangesOnlyWhatsGiven() {
        EngineParams changed = TestParams.defaults().with(Map.of("bmr.windowDays", 14));

        assertThat(changed.bmrWindowDays()).isEqualTo(14);
        assertThat(changed.bmrKcalPerKg()).isEqualTo(TestParams.defaults().bmrKcalPerKg());
        assertThatThrownBy(() -> TestParams.defaults().with(Map.of("voice.pauseMs", 1)))
                .hasMessageContaining("Not an engine setting");
    }

    @Test
    void everyMethodChoiceInSettingsHasAStrategyAndBackAgain() {
        SettingsCatalog catalog = new SettingsCatalog();
        EnergyModel model = EnergyModel.standard();

        assertThat(catalog.find("trend.method").orElseThrow().choices())
                .containsExactlyInAnyOrderElementsOf(model.trendMethodNames());
        assertThat(catalog.find("bmr.method").orElseThrow().choices())
                .containsExactlyInAnyOrderElementsOf(model.bmrMethodNames());
        for (ActiveKcalSource source : ActiveKcalSource.values()) {
            assertThat(catalog.find("activity.activeKcalSource").orElseThrow().choices())
                    .contains(source.setting());
        }
    }
}
