package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.engine.DayStatus;
import app.relentless.engine.EngineParams;
import app.relentless.engine.ProvenanceMix;
import app.relentless.settings.SettingDefinition;
import app.relentless.settings.SettingsCatalog;
import app.relentless.stats.source.DayRecord;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Steps as active kcal (§5.4), with made-up figures. */
class StepsKcalTest {

    private static final LocalDate DAY = LocalDate.of(2026, 3, 10);

    @Test
    void stepsBurnByBodyweight() {
        NavigableMap<LocalDate, Double> weighIns = new TreeMap<>(Map.of(DAY.minusDays(3), 80.0, DAY.plusDays(2), 70.0));

        // 10,000 steps × 0.0005 kcal per step per kg × 80 kg, the latest weigh-in before the day.
        assertThat(SnapshotLoader.stepsKcal(record(DAY, 10_000.0), weighIns, params()))
                .isEqualTo(400.0);
        // Before any weigh-in, the first one after is used.
        assertThat(SnapshotLoader.stepsKcal(record(DAY.minusDays(5), 10_000.0), weighIns, params()))
                .isEqualTo(400.0);
        assertThat(SnapshotLoader.stepsKcal(record(DAY.plusDays(3), 10_000.0), weighIns, params()))
                .isEqualTo(350.0);
        // No steps, or no weight at all: nothing to count.
        assertThat(SnapshotLoader.stepsKcal(record(DAY, null), weighIns, params()))
                .isNull();
        assertThat(SnapshotLoader.stepsKcal(record(DAY, 10_000.0), new TreeMap<>(), params()))
                .isNull();
        // A logged activity's steps (a backfilled day's, say) come with their own kcal.
        DayRecord loggedOnly =
                new DayRecord(DAY, DayStatus.CLOSED, 1, null, null, 300.0, null, null, 6_000.0, 0, 0, false, null);
        assertThat(SnapshotLoader.stepsKcal(loggedOnly, weighIns, params())).isNull();
    }

    @Test
    void aGymSessionAddsOnlyWhatTheWatchDidntMeasure() {
        DayRecord gym = new DayRecord(
                DAY,
                DayStatus.CLOSED,
                2,
                null,
                null,
                320.0,
                650.0,
                ProvenanceMix.NONE,
                8_000.0,
                1,
                250,
                false,
                8_000.0);
        assertThat(gym.loggedBeyondWatchKcal()).isEqualTo(70.0);
        DayRecord none = new DayRecord(DAY, DayStatus.CLOSED, 0, null, null, null, 650.0, null, null, 0);
        assertThat(none.loggedBeyondWatchKcal()).isNull();
    }

    private static DayRecord record(LocalDate date, Double steps) {
        return new DayRecord(date, DayStatus.CLOSED, 1, null, null, null, null, null, steps, 0);
    }

    private static EngineParams params() {
        SettingsCatalog catalog = new SettingsCatalog();
        Map<String, Object> values = new LinkedHashMap<>();
        for (String key : EngineParams.KEYS) {
            SettingDefinition definition = catalog.find(key).orElseThrow();
            JsonNode node = definition.defaultValue();
            values.put(
                    key,
                    node == null || node.isNull()
                            ? null
                            : node.isIntegralNumber()
                                    ? node.intValue()
                                    : node.isNumber() ? node.doubleValue() : node.stringValue());
        }
        return EngineParams.from(values);
    }
}
