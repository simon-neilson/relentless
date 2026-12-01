package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.engine.DayStatus;
import app.relentless.engine.EngineParams;
import app.relentless.settings.SettingDefinition;
import app.relentless.settings.SettingsCatalog;
import app.relentless.stats.source.DayRecord;
import app.relentless.stats.source.Movement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Steps as active kcal (§5.4), with made-up figures. */
class StepsKcalTest {

    private static final LocalDate DAY = LocalDate.of(2026, 3, 10);
    private static final ZoneId ZONE = ZoneId.of("Australia/Sydney");

    @Test
    void stepsBurnByBodyweight() {
        NavigableMap<LocalDate, Double> weighIns = new TreeMap<>(Map.of(DAY.minusDays(3), 80.0, DAY.plusDays(2), 70.0));

        // 10,000 steps × 0.00038 kcal per step per kg × 80 kg, the latest weigh-in before the day.
        assertThat(kcal(record(DAY, 10_000.0), weighIns)).isEqualTo(304.0);
        // Before any weigh-in, the first one after is used.
        assertThat(kcal(record(DAY.minusDays(5), 10_000.0), weighIns)).isEqualTo(304.0);
        assertThat(kcal(record(DAY.plusDays(3), 10_000.0), weighIns)).isEqualTo(266.0);
        // No steps, or no weight at all: nothing to count.
        assertThat(kcal(record(DAY, null), weighIns)).isNull();
        assertThat(kcal(record(DAY, 10_000.0), new TreeMap<>())).isNull();
        // A logged activity's steps (a backfilled day's, say) come with their own kcal.
        DayRecord loggedOnly =
                new DayRecord(DAY, DayStatus.CLOSED, 1, null, null, 300.0, null, null, 6_000.0, 0, 0, false, null);
        assertThat(kcal(loggedOnly, weighIns)).isNull();
    }

    @Test
    void theDistanceAndFloorsCountWhereTheDeviceGivesThem() {
        NavigableMap<LocalDate, Double> weighIns = new TreeMap<>(Map.of(DAY, 90.0));
        // 10,000 steps over 8 km: 8 × 0.5 kcal per km per kg × 90 kg = 360, plus 10 floors × 0.027 × 90 = 24.3.
        DayRecord day = withMovement(10_000.0, new Movement(8.0, 10.0, null, List.of(), null));
        StepsBurn burn = SnapshotLoader.stepsBurn(day, weighIns, params(), ZONE);
        assertThat(burn.kcal()).isEqualTo(384.3);
        assertThat(burn.km()).isEqualTo(8.0);
        // A longer stride, a faster pace, covers more ground in the same steps and counts for more.
        assertThat(SnapshotLoader.stepsBurn(
                                withMovement(10_000.0, new Movement(9.5, null, null, List.of(), null)),
                                weighIns,
                                params(),
                                ZONE)
                        .kcal())
                .isEqualTo(427.5);
        // A distance that doesn't fit the steps (a 3 m stride) is ignored: the steps rate is used.
        assertThat(SnapshotLoader.stepsBurn(
                                withMovement(10_000.0, new Movement(30.0, null, null, List.of(), null)),
                                weighIns,
                                params(),
                                ZONE)
                        .kcal())
                .isEqualTo(342.0);
    }

    @Test
    void stepsTakenDuringASessionCountThereNotAsSteps() {
        NavigableMap<LocalDate, Double> weighIns = new TreeMap<>(Map.of(DAY, 90.0));
        List<Integer> hours = new java.util.ArrayList<>(java.util.Collections.nCopies(24, 0));
        hours.set(8, 1_000);
        hours.set(17, 1_200);
        hours.set(18, 800);
        hours.set(12, 7_000);
        // A gym session from 17:30 to 18:30 takes half of each hour: 600 + 400 = 1,000 steps.
        Instant start = DAY.atTime(17, 30).atZone(ZONE).toInstant();
        Movement movement =
                new Movement(null, null, hours, List.of(new Movement.Window(start, start.plusSeconds(3600))), null);
        StepsBurn burn = SnapshotLoader.stepsBurn(withMovement(10_000.0, movement), weighIns, params(), ZONE);
        assertThat(burn.sessionSteps()).isEqualTo(1_000.0);
        // 9,000 × 0.00038 × 90.
        assertThat(burn.kcal()).isEqualTo(307.8);
        // The same session seen twice, by the app and a watch, is left out once.
        Movement twice = new Movement(
                null,
                null,
                hours,
                List.of(
                        new Movement.Window(start, start.plusSeconds(3600)),
                        new Movement.Window(start.plusSeconds(600), start.plusSeconds(3000))),
                null);
        assertThat(SnapshotLoader.stepsBurn(withMovement(10_000.0, twice), weighIns, params(), ZONE)
                        .sessionSteps())
                .isEqualTo(1_000.0);
    }

    private static Double kcal(DayRecord record, NavigableMap<LocalDate, Double> weighIns) {
        return SnapshotLoader.stepsBurn(record, weighIns, params(), ZONE).kcal();
    }

    private static DayRecord withMovement(Double steps, Movement movement) {
        return new DayRecord(
                DAY, DayStatus.CLOSED, 1, null, null, null, null, null, steps, 0, 0, false, steps, 0, movement);
    }

    private static DayRecord record(LocalDate date, Double steps) {
        return new DayRecord(date, DayStatus.CLOSED, 1, null, null, null, null, null, steps, 0);
    }

    static EngineParams params() {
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
