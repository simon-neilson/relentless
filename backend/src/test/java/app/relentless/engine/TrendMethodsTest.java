package app.relentless.engine;

import static app.relentless.engine.Days.day;
import static app.relentless.engine.Days.weighIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Instant;
import java.util.List;
import java.util.NavigableMap;
import org.junit.jupiter.api.Test;

/** Trend weight (SPEC §5.2), hand-worked. */
class TrendMethodsTest {

    private final EwmaTrend ewma = new EwmaTrend();
    private final RollingMeanTrend rolling = new RollingMeanTrend();

    @Test
    void ewmaStartsAtTheFirstReadingAndHoldsOnDaysWithout() {
        // α = 0.1: T1 = 100; T2 held; T3 = 100 + 0.1 × (99 − 100) = 99.9; T4 = 99.9 + 0.1 × (101 − 99.9) = 100.01
        NavigableMap<java.time.LocalDate, Double> trend =
                ewma.trend(List.of(weighIn(0, 100), weighIn(2, 99), weighIn(3, 101)), day(5), TestParams.defaults());

        assertThat(trend).containsOnlyKeys(day(0), day(1), day(2), day(3), day(4), day(5));
        assertThat(trend.get(day(0))).isEqualTo(100);
        assertThat(trend.get(day(1))).isEqualTo(100);
        assertThat(trend.get(day(2))).isCloseTo(99.9, within(1e-9));
        assertThat(trend.get(day(3))).isCloseTo(100.01, within(1e-9));
        assertThat(trend.get(day(5))).isCloseTo(100.01, within(1e-9));
    }

    @Test
    void ewmaUsesTheAlphaSetting() {
        NavigableMap<java.time.LocalDate, Double> trend =
                ewma.trend(List.of(weighIn(0, 100), weighIn(1, 90)), day(1), TestParams.with("trend.weightAlpha", 0.5));

        assertThat(trend.get(day(1))).isCloseTo(95, within(1e-9));
    }

    @Test
    void aNewDefinitionGroupStartsTheTrendAgain() {
        Reading moved = new Reading(day(2), null, 90, 1, Provenance.PRECISE);

        NavigableMap<java.time.LocalDate, Double> trend =
                ewma.trend(List.of(weighIn(0, 100), weighIn(1, 100), moved), day(2), TestParams.defaults());

        assertThat(trend.get(day(2))).isEqualTo(90);
    }

    @Test
    void ewmaStartsAgainFromReadingsThatAllSitWellAwayFromIt() {
        // An old reading of 90, then three a long way above it. α = 0.1 would take weeks to catch up:
        // day 3: 90 + 0.1 × (95 − 90) = 90.5; day 4: 90.5 + 0.1 × (96 − 90.5) = 91.05; day 5 is the
        // third reading more than 2.5% above, so the trend starts again from their mean, 95.5.
        TrendLine line = ewma.line(
                List.of(weighIn(0, 90), weighIn(3, 95), weighIn(4, 96), weighIn(5, 95.5), weighIn(6, 95)),
                day(7),
                TestParams.defaults());

        assertThat(line.values().get(day(3))).isCloseTo(90.5, within(1e-9));
        assertThat(line.values().get(day(4))).isCloseTo(91.05, within(1e-9));
        assertThat(line.values().get(day(5))).isCloseTo(95.5, within(1e-9));
        assertThat(line.values().get(day(6))).isCloseTo(95.45, within(1e-9)); // 95.5 + 0.1 × (95 − 95.5)
        assertThat(line.restarts()).containsExactly(day(5));
    }

    @Test
    void ewmaKeepsItsCourseThroughOrdinarySwings() {
        // Readings within 2.5% of the trend, or a run broken by one close to it, never start it again.
        TrendLine line = ewma.line(
                List.of(
                        weighIn(0, 80),
                        weighIn(1, 81.5),
                        weighIn(2, 78.6),
                        weighIn(3, 83),
                        weighIn(4, 83),
                        weighIn(5, 80.5),
                        weighIn(6, 83),
                        weighIn(7, 76),
                        weighIn(8, 84)),
                day(8),
                TestParams.defaults());

        assertThat(line.restarts()).isEmpty();
    }

    @Test
    void ewmaStartsAgainFromTheFirstReadingAfterALongGap() {
        TrendLine line = ewma.line(List.of(weighIn(0, 70), weighIn(40, 71)), day(41), TestParams.defaults());

        assertThat(line.values().get(day(39))).isEqualTo(70);
        assertThat(line.values().get(day(40))).isEqualTo(71);
        assertThat(line.restarts()).containsExactly(day(40));
    }

    @Test
    void theRestartRulesCanBeTurnedOff() {
        EngineParams off = TestParams.with("trend.restartReadings", 0, "trend.restartGapDays", 0);

        TrendLine line = ewma.line(
                List.of(weighIn(0, 90), weighIn(3, 95), weighIn(4, 96), weighIn(5, 95.5), weighIn(60, 95)),
                day(60),
                off);

        assertThat(line.restarts()).isEmpty();
        assertThat(line.values().get(day(5))).isCloseTo(91.05 + 0.1 * (95.5 - 91.05), within(1e-9));
    }

    @Test
    void rollingMeanMarksAReadingAfterALongGapAsARestart() {
        EngineParams params = TestParams.with("trend.method", "rollingMean");

        TrendLine line = rolling.line(List.of(weighIn(0, 70), weighIn(1, 70), weighIn(40, 72)), day(40), params);

        assertThat(line.restarts()).containsExactly(day(40));
        assertThat(line.values().get(day(40))).isEqualTo(72);
    }

    @Test
    void nothingBeforeTheFirstReadingOrWithoutReadings() {
        assertThat(ewma.trend(List.of(), day(3), TestParams.defaults())).isEmpty();
        assertThat(ewma.trend(List.of(weighIn(5, 80)), day(3), TestParams.defaults()))
                .isEmpty();
    }

    @Test
    void rollingMeanAveragesTheWindowAndHoldsWhenItEmpties() {
        EngineParams params = TestParams.with("trend.method", "rollingMean", "trend.windowDays", 3);

        NavigableMap<java.time.LocalDate, Double> trend =
                rolling.trend(List.of(weighIn(0, 100), weighIn(1, 98), weighIn(2, 96)), day(7), params);

        assertThat(trend.get(day(0))).isEqualTo(100);
        assertThat(trend.get(day(1))).isEqualTo(99);
        assertThat(trend.get(day(2))).isEqualTo(98);
        assertThat(trend.get(day(3))).isEqualTo(97); // 98 and 96
        assertThat(trend.get(day(4))).isEqualTo(96);
        assertThat(trend.get(day(7))).isEqualTo(96); // window empty: held
    }

    @Test
    void firstReadingOfTheDayWins() {
        Instant morning = Instant.parse("2026-03-01T20:00:00Z");
        Instant evening = Instant.parse("2026-03-02T08:00:00Z");
        List<Reading> readings = List.of(
                new Reading(day(0), evening, 101.5, 0, Provenance.PRECISE),
                new Reading(day(0), null, 103, 0, Provenance.PRECISE),
                new Reading(day(0), morning, 100.2, 0, Provenance.PRECISE));

        assertThat(Reading.firstPerDay(readings))
                .singleElement()
                .extracting(Reading::value)
                .isEqualTo(100.2);
    }
}
