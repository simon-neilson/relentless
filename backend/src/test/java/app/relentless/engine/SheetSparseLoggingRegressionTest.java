package app.relentless.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The regression fixture for the old sheet's failure (SPEC §5.3, §5.7). When logging thinned out
 * from June, the sheet's Estimated BMR slid to about 1,000 kcal by August. Blending in the starting
 * estimate when coverage is low keeps it plausible.
 */
class SheetSparseLoggingRegressionTest {

    private static final double TRUE_BMR = 2200;
    private final EnergyModel model = EnergyModel.standard();
    private final SheetFixture fixture = SheetFixture.load();
    private final EngineParams params = TestParams.with("bmr.startKcal", 2200);
    /** bmr.minCoverage = 0 trusts whatever was observed, as the sheet did, and nothing is held. */
    private final EngineParams sheetLike = params.with(Map.of("bmr.minCoverage", 0.0, "bmr.holdToBand", false));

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
