package app.relentless.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The regression fixture for the old sheet's failure (SPEC §5.3, §5.7). When logging thinned out
 * from June, and the days that were logged were logged only in part, the sheet's Estimated BMR slid
 * to about 1,000 kcal by August.
 *
 * <p>The default method doesn't follow it down: it weighs a sum by its data, few logged days stand
 * only loosely for the rest, and a run of sums far below a figure months of good data had pinned
 * hardly counts. The earlier method, {@code windowed}, stays plausible by blending in the starting
 * estimate when coverage is low.
 */
class SheetSparseLoggingRegressionTest {

    private static final double TRUE_BMR = 2200;
    private final EnergyModel model = EnergyModel.standard();
    private final SheetFixture fixture = SheetFixture.load();
    private final EngineParams evidence = TestParams.with("bmr.startKcal", 2200);
    private final EngineParams params = evidence.with(Map.of("bmr.method", "windowed"));
    /** bmr.minCoverage = 0 trusts whatever was observed, as the sheet did, and nothing is held. */
    private final EngineParams sheetLike = params.with(Map.of("bmr.minCoverage", 0.0, "bmr.holdToBand", false));

    @Test
    void theDefaultMethodFindsTheTrueValueInTheWellLoggedMonths() {
        Collection<DayResult> spring = model.run(fixture.inputs(), evidence, SheetFixture.LAST)
                .between(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 5, 31))
                .values();

        for (DayResult day : spring) {
            // Steadier than the earlier method, which wandered up to 450 either way.
            assertThat(day.bmr().estimate()).isCloseTo(TRUE_BMR, within(150.0));
            assertThat(day.bmr().confidence()).isEqualTo(BmrPoint.Confidence.FIRM);
        }
        assertThat(spring.stream()
                        .mapToDouble(d -> d.bmr().estimate())
                        .average()
                        .orElseThrow())
                .isCloseTo(TRUE_BMR, within(60.0));
    }

    @Test
    void theDefaultMethodDoesntFollowPartLoggedDaysDown() {
        Timeline timeline = model.run(fixture.inputs(), evidence, SheetFixture.LAST);
        Timeline old = model.run(fixture.inputs(), sheetLike, SheetFixture.LAST);

        for (DayResult day : augustDays(timeline)) {
            BmrPoint bmr = day.bmr();
            // Each sum those days is about 1,100 under the truth, from few of its days.
            assertThat(bmr.coverage()).isLessThan(0.7);
            assertThat(bmr.estimate()).isCloseTo(TRUE_BMR, within(300.0));
            assertThat(bmr.plausibility()).isEqualTo(BmrPoint.Plausibility.WITHIN_BAND);
            assertThat(bmr.estimate()).isGreaterThan(old.on(day.date()).bmr().estimate() + 400);
            assertThat(bmr.leaningOnPrior()).isFalse();
        }
    }

    @Test
    void theFixtureReproducesTheOldCollapseWhenNothingIsBlendedIn() {
        Timeline timeline = model.run(fixture.inputs(), sheetLike, SheetFixture.LAST);

        double augustLow = augustDays(timeline).stream()
                .mapToDouble(d -> d.bmr().estimate())
                .min()
                .orElseThrow();
        assertThat(augustLow).isLessThan(1300);
        assertThat(timeline.on(SheetFixture.LAST).bmr().lowConfidence()).isTrue();
    }

    @Test
    void blendingInTheStartingEstimateKeepsAugustPlausible() {
        Timeline old = model.run(fixture.inputs(), sheetLike, SheetFixture.LAST);
        Timeline timeline = model.run(fixture.inputs(), params, SheetFixture.LAST);

        for (DayResult day : augustDays(timeline)) {
            BmrPoint bmr = day.bmr();
            assertThat(bmr.coverage()).isLessThan(params.bmrMinCoverage());
            assertThat(bmr.leaningOnPrior()).isTrue();
            // Inside the plausible band (2,200 × 0.75 = 1,650 and up). A day whose own sum fell
            // outside it is still flagged, because that sum was held to the band.
            assertThat(bmr.plausibility()).isEqualTo(BmrPoint.Plausibility.WITHIN_BAND);
            assertThat(bmr.lowConfidence()).isEqualTo(bmr.held());
            assertThat(bmr.estimate()).isBetween(bmr.bandLow(), bmr.bandHigh());
            assertThat(bmr.estimate()).isGreaterThan(old.on(day.date()).bmr().estimate() + 400);
        }
    }

    @Test
    void wellLoggedMonthsRecoverTheTrueValue() {
        Collection<DayResult> spring = model.run(fixture.inputs(), params, SheetFixture.LAST)
                .between(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 5, 31))
                .values();

        for (DayResult day : spring) {
            assertThat(day.bmr().coverage()).isGreaterThan(0.7);
            assertThat(day.bmr().lambda()).isEqualTo(1);
            // Day to day it wanders with the weigh-in scatter, but it stays near the truth...
            assertThat(day.bmr().estimate()).isCloseTo(TRUE_BMR, within(450.0));
        }
        // ...and on average it is the truth.
        assertThat(spring.stream()
                        .mapToDouble(d -> d.bmr().estimate())
                        .average()
                        .orElseThrow())
                .isCloseTo(TRUE_BMR, within(100.0));
    }

    @Test
    void trendWeightFollowsTheFortnightlyWeightPoints() {
        Timeline timeline = model.run(fixture.inputs(), params, SheetFixture.LAST);

        // The fixture's fortnightly weight points.
        assertThat(timeline.on(SheetFixture.FIRST.plusDays(30)).trendWeight()).isCloseTo(90.7, within(1.5));
        assertThat(timeline.on(LocalDate.of(2026, 4, 4)).trendWeight()).isCloseTo(86.8, within(1.2));
        assertThat(timeline.on(SheetFixture.LAST).trendWeight()).isCloseTo(84.4, within(1.2));
    }

    private static Collection<DayResult> augustDays(Timeline timeline) {
        return timeline.between(LocalDate.of(2026, 8, 1), SheetFixture.LAST).values();
    }
}
