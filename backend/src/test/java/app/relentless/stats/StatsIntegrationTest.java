package app.relentless.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** The stats API end to end, over the sheet-shaped fixture (SPEC §5.5, FR-TRD-01 to FR-TRD-06). */
@Import(FakeEntriesConfig.class)
class StatsIntegrationTest extends IntegrationTest {

    @Autowired
    private FakeEntries entries;

    private TestUser user;

    @BeforeEach
    void loadFixture() {
        user = api.registerUser();
        entries.loadSheetFixture(user.id());
        api.patch("/api/v1/settings", user.accessToken(), Map.of("bmr.startKcal", 2200));
    }

    @Test
    void aFigureWithCoverageAndProvenance() {
        JsonNode stat = get(
                "/api/v1/stats?metric=intake.kcal&window=range:2026-02-01..2026-02-28&aggregation=mean&series=true");

        assertThat(stat.get("unit").stringValue()).isEqualTo("kcal");
        assertThat(stat.get("value").doubleValue()).isBetween(1500.0, 3500.0);
        assertThat(stat.get("coverage").doubleValue()).isBetween(0.8, 1.0);
        assertThat(stat.get("daysUsed").intValue()).isGreaterThan(20);
        assertThat(stat.get("provenanceMix").get("estimated").doubleValue()).isBetween(0.1, 0.6);
        assertThat(stat.get("series").size()).isEqualTo(stat.get("daysUsed").intValue());
        assertThat(stat.get("paramsHash").stringValue()).hasSize(16);
    }

    @Test
    void sparseLoggingShowsInCoverage() {
        JsonNode stat = get("/api/v1/stats?metric=intake.kcal&window=range:2026-07-01..2026-07-31&aggregation=mean");

        assertThat(stat.get("coverage").doubleValue()).isLessThan(0.45);
    }

    @Test
    void perWeekCounts() {
        JsonNode workouts =
                get("/api/v1/stats?metric=workouts.count&window=range:2026-02-02..2026-02-15&aggregation=perWeek");

        assertThat(workouts.get("value").doubleValue()).isCloseTo(3, within(0.01));
    }

    @Test
    void noDataIsNullWithZeroCoverage() {
        TestUser empty = api.registerUser();

        JsonNode stat = api.body(
                api.get("/api/v1/stats?metric=intake.kcal&window=last:7&aggregation=mean", empty.accessToken()));

        assertThat(stat.get("value").isNull()).isTrue();
        assertThat(stat.get("coverage").doubleValue()).isZero();
        assertThat(stat.get("available").booleanValue()).isTrue();
    }

    @Test
    void anotherUsersDataIsNeverSeen() {
        TestUser other = api.registerUser();

        JsonNode chart = api.body(api.get("/api/v1/trends/body-energy?window=all", other.accessToken()));

        assertThat(chart.get("days").size()).isEqualTo(1); // just today, empty
        assertThat(chart.get("summary").get("weightTrend").isNull()).isTrue();
    }

    @Test
    void aProvidedMetricWithNoDataIsNullNotZero() {
        JsonNode sleep = get("/api/v1/stats?metric=sleep.duration&window=last:7&aggregation=mean");
        assertThat(sleep.get("available").booleanValue()).isTrue();
        assertThat(sleep.get("value").isNull()).isTrue();

        // A provided metric nothing supplies is unavailable, never zero.
        JsonNode unknown = get("/api/v1/stats?metric=heart.variability&window=last:7&aggregation=mean");
        assertThat(unknown.get("available").booleanValue()).isFalse();
        assertThat(unknown.get("value").isNull()).isTrue();
    }

    @Test
    void badInputIsA400() {
        assertThat(api.get("/api/v1/stats?metric=intake.kcal&window=fortnight&aggregation=mean", user.accessToken()))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.get("/api/v1/stats?metric=nonsense&window=last:7", user.accessToken()))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.get("/api/v1/stats/explain?figure=aggregate", user.accessToken()))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void theBodyAndEnergyChart() {
        JsonNode chart = get("/api/v1/trends/body-energy?window=range:2025-12-13..2026-08-08");

        assertThat(chart.get("days").size()).isEqualTo(239);
        assertThat(chart.get("startBmr").doubleValue()).isEqualTo(2200);
        JsonNode summary = chart.get("summary");
        assertThat(summary.get("weightTrend").doubleValue()).isCloseTo(84.4, within(1.2));
        assertThat(summary.get("weightChange").doubleValue()).isLessThan(-6);
        assertThat(summary.get("waistChange").doubleValue()).isLessThan(-6);
        assertThat(chart.get("coverage").get("intake").doubleValue()).isBetween(0.6, 0.85);
        JsonNode last = chart.get("days").get(238);
        assertThat(last.get("date").stringValue()).isEqualTo("2026-08-08");
        // Months of weigh-ins and logged days pin the figure: it stands on its own data, inside the
        // expected range, though the last sparse weeks say something too far out to count.
        assertThat(last.get("bmrConfidence").stringValue()).isEqualTo("FIRM");
        assertThat(last.get("bmrLeaningOnPrior").booleanValue()).isFalse();
        assertThat(last.get("bmrLowConfidence").booleanValue()).isFalse();
        // So there's nothing to say under it: the note is its sheet's label, and a firm figure has none.
        assertThat(summary.get("bmrNote").isNull()).isTrue();
        // The first day has only the starting figure to go on.
        JsonNode first = chart.get("days").get(0);
        assertThat(first.get("bmr").doubleValue()).isEqualTo(2200);
        assertThat(first.get("bmrConfidence").stringValue()).isEqualTo("STARTING");
        assertThat(first.get("bmrLeaningOnPrior").booleanValue()).isTrue();
        assertThat(chart.get("params").get("bmr.windowDays").intValue()).isEqualTo(28);
        long newLows = 0;
        for (JsonNode day : chart.get("days")) {
            newLows += day.get("weightNewLow").booleanValue() ? 1 : 0;
        }
        assertThat(newLows).isPositive();
    }

    @Test
    void todaysFigures() {
        JsonNode day = get("/api/v1/stats/days/2026-08-08");

        assertThat(day.get("status").stringValue()).isEqualTo("CLOSED");
        assertThat(day.get("intake").get("kcal").doubleValue()).isEqualTo(2371);
        assertThat(day.get("activeKcal").doubleValue()).isEqualTo(989);
        assertThat(day.get("activeSource").stringValue()).isEqualTo("added");
        double bmr = day.get("estimatedBmr").get("value").doubleValue();
        assertThat(day.get("out").doubleValue()).isCloseTo(bmr + 989, within(0.02));
        assertThat(day.get("balance").doubleValue()).isCloseTo(2371 - bmr - 989, within(0.02));
        assertThat(day.get("estimatedBmr").get("startingEstimate").doubleValue())
                .isEqualTo(2200);
        // The few words under the figure are its working sheet's label: none for a firm figure, and on
        // the first day, with only the starting figure to go on, that it's a rough estimate.
        assertThat(day.get("estimatedBmr").get("note").isNull()).isTrue();
        assertThat(get("/api/v1/stats/days/2025-12-13")
                        .get("estimatedBmr")
                        .get("note")
                        .stringValue())
                .isEqualTo("Rough estimate");
        assertThat(day.get("weight").get("unit").stringValue()).isEqualTo("kg");
        assertThat(day.get("weight").get("trend").doubleValue()).isCloseTo(84.4, within(1.2));
        assertThat(day.get("targets").isArray()).isTrue();
    }

    @Test
    void showTheWorkingForEstimatedBmr() {
        JsonNode panel = get("/api/v1/stats/explain?figure=bmr.estimate&date=2026-08-08");

        assertThat(panel.get("formula").stringValue()).isEqualTo("eaten − (resting + active) = weight change");
        assertThat(panel.get("worked").stringValue())
                .contains("these 9 days on their own = ")
                .contains("resting burn = ");
        assertThat(panel.get("window").get("days").intValue()).isEqualTo(28);
        assertThat(panel.get("inputs").size()).isEqualTo(28);
        // The settings the method in use reads, and none that only the earlier method does.
        assertThat(panel.get("settings").findValuesAsString("key"))
                .contains("bmr.method", "bmr.windowDays", "bmr.weighInSwingPct", "bmr.daySwingPct")
                .doesNotContain("bmr.minCoverage", "bmr.smoothingBeta", "bmr.weightReconstructed");
        assertThat(panel.get("settings").get(0).get("description").stringValue())
                .isNotBlank();

        // The sheet: the figure and how sure it is, why in two lines, and the one thing to do.
        JsonNode bmr = panel.get("bmr");
        assertThat(bmr.get("method").stringValue()).isEqualTo("evidence");
        assertThat(bmr.get("about").stringValue()).isNotBlank();
        assertThat(bmr.get("confidence").stringValue()).isEqualTo("FIRM");
        assertThat(bmr.get("confidenceLabel").stringValue()).isEqualTo("Firm");
        assertThat(bmr.get("plusMinus").doubleValue()).isBetween(100.0, 250.0);
        assertThat(bmr.get("why")).hasSize(2);
        assertThat(bmr.get("why").get(0).stringValue())
                .startsWith("The 5 days you logged between your weigh-ins on 19 and 28 July put it at ")
                .endsWith(" on their own.");
        assertThat(panel.get("summary").stringValue())
                .contains(bmr.get("why").get(0).stringValue());

        // The weight change is read along the line through the weigh-ins of the stretch that's logged.
        // The weigh-ins before and after it have nothing logged around them, so they aren't used, and
        // each run of them is named.
        assertThat(bmr.get("fromWeighIns").booleanValue()).isTrue();
        assertThat(bmr.get("weighIns").size()).isEqualTo(8);
        assertThat(bmr.get("weighInsApart").size()).isEqualTo(9);
        assertThat(bmr.get("segments").size()).isEqualTo(1);
        assertThat(bmr.get("periodDays").intValue()).isEqualTo(9);
        assertThat(bmr.get("daysLogged").intValue()).isEqualTo(5);
        assertThat(bmr.get("days").size()).isEqualTo(9);
        assertThat(bmr.get("daysTitle").stringValue()).isEqualTo("5 of the 9 days count");
        assertThat(bmr.get("notes")).hasSize(2);
        assertThat(bmr.get("notes").get(0).stringValue()).contains("aren't used: the days after them aren't logged");
        assertThat(bmr.get("notes").get(1).stringValue()).contains("aren't used yet: nothing is logged after");
        // eaten − (resting + active) = weight change, in whole numbers that add up as they're shown.
        JsonNode equation = bmr.get("equation");
        assertThat(equation.get("eaten").doubleValue()
                        - (equation.get("resting").doubleValue()
                                + equation.get("active").doubleValue()))
                .isEqualTo(equation.get("weightChange").doubleValue());
        // Five light days out of nine say something too far from the figure to take at its word, so
        // it doesn't move, and what to do is about the logging. A figure that didn't move has no row
        // for the day before, and a sum that can't be taken at its word no give or take.
        assertThat(bmr.get("held").booleanValue()).isTrue();
        JsonNode scale = bmr.get("scale");
        assertThat(scale.findValuesAsString("role")).containsExactly("DAYS", "FIGURE");
        assertThat(scale.get(0).get("value").doubleValue())
                .isEqualTo(equation.get("resting").doubleValue());
        assertThat(scale.get(0).get("plusMinus").isNull()).isTrue();
        assertThat(bmr.get("why").get(1).stringValue())
                .startsWith("That's well below your resting burn, and 4 of those 9 days aren't logged, so it hardly"
                        + " counts: that day it stays at ");
        assertThat(bmr.get("next").stringValue()).startsWith("The days you logged are too light");

        // The values the app draws, and the same day looking back other numbers of days.
        assertThat(bmr.get("prior").doubleValue()).isEqualTo(2200);
        assertThat(scale.get(1).get("value").doubleValue())
                .isEqualTo(panel.get("value").doubleValue());
        assertThat(bmr.get("history").size()).isEqualTo(28);
        assertThat(bmr.get("lookBack").findValues("days").stream().map(JsonNode::intValue))
                .containsExactly(7, 14, 21, 28);
        JsonNode yours = bmr.get("lookBack").get(3);
        assertThat(yours.get("yours").booleanValue()).isTrue();
        assertThat(yours.get("estimate").doubleValue())
                .isEqualTo(panel.get("value").doubleValue());
    }

    @Test
    void showTheWorkingForTheEarlierMethod() {
        api.patch("/api/v1/settings", user.accessToken(), Map.of("bmr.method", "windowed"));
        JsonNode panel = get("/api/v1/stats/explain?figure=bmr.estimate&date=2026-08-08");

        assertThat(panel.get("formula").stringValue()).contains("B_raw = λ × sum used + (1 − λ) × starting figure");
        assertThat(panel.get("worked").stringValue()).contains("B_raw = ").contains("2,200");
        assertThat(panel.get("coverage").doubleValue()).isLessThan(0.7);
        assertThat(panel.get("notes").get(0).stringValue()).startsWith("Mixed with your starting figure");
        assertThat(panel.get("settings").findValuesAsString("key"))
                .contains("bmr.minCoverage", "bmr.smoothingBeta")
                .doesNotContain("bmr.weighInSwingPct");

        JsonNode bmr = panel.get("bmr");
        assertThat(bmr.get("method").stringValue()).isEqualTo("windowed");
        // It reads the weight trend, and works out no give or take, so it claims none.
        assertThat(bmr.get("fromWeighIns").booleanValue()).isFalse();
        assertThat(bmr.get("confidence").isNull()).isTrue();
        assertThat(bmr.get("plusMinus").isNull()).isTrue();
        assertThat(bmr.get("why")).hasSize(2);
        JsonNode scale = bmr.get("scale");
        assertThat(scale.get(scale.size() - 1).get("role").stringValue()).isEqualTo("FIGURE");
        assertThat(scale.get(scale.size() - 1).get("value").doubleValue())
                .isEqualTo(panel.get("value").doubleValue());
    }

    @Test
    void showTheWorkingForTheOtherFigures() {
        JsonNode smoothed = get("/api/v1/stats/explain?figure=energy.balanceSmoothed&date=2026-03-15");
        assertThat(smoothed.get("worked").stringValue()).contains("÷");
        assertThat(smoothed.get("inputs").size()).isEqualTo(14);

        JsonNode trend = get("/api/v1/stats/explain?figure=weight.trend&date=2026-03-15");
        assertThat(trend.get("formula").stringValue()).contains("α");
        assertThat(trend.get("unit").stringValue()).isEqualTo("kg");

        JsonNode weekly = get(
                "/api/v1/stats/explain?figure=aggregate&metric=intake.protein&window=week:2026-03-11&aggregation=mean");
        assertThat(weekly.get("label").stringValue()).isEqualTo("Protein (mean)");
        assertThat(weekly.get("inputs").size()).isBetween(5, 7);

        JsonNode balance = get("/api/v1/stats/explain?figure=energy.balance&date=2026-03-15");
        assertThat(balance.get("formula").stringValue()).isEqualTo("balance = intake − (B + active)");

        // As pictures (FR-TRD-06): the equation as terms, and the last four weeks.
        JsonNode picture = balance.get("picture");
        assertThat(picture.get("terms").findValuesAsString("role")).containsExactly("eaten", "resting", "active");
        assertThat(picture.get("terms").get(0).get("op").isNull()).isTrue();
        assertThat(picture.get("terms").get(1).get("op").stringValue()).isEqualTo("−");
        double sum = picture.get("terms").get(0).get("value").doubleValue()
                - picture.get("terms").get(1).get("value").doubleValue()
                - picture.get("terms").get(2).get("value").doubleValue();
        assertThat(Math.abs(sum)).isCloseTo(picture.get("result").get("value").doubleValue(), within(1.5));
        assertThat(picture.get("history")).hasSize(28);
        assertThat(picture.get("history").get(27).get("date").stringValue()).isEqualTo("2026-03-15");
        assertThat(smoothed.get("picture").get("terms").get(1).get("op").stringValue())
                .isEqualTo("÷");
        assertThat(trend.get("picture").get("result").get("role").stringValue()).isEqualTo("weight");
        assertThat(get("/api/v1/stats/explain?figure=bmr.estimate&date=2026-08-08")
                        .get("picture")
                        .isNull())
                .isTrue();
    }

    @Test
    void theWorkingIsInPoundsWhereBodyWeightIs() {
        JsonNode kgTrend = get("/api/v1/stats/explain?figure=weight.trend&date=2026-03-15");
        JsonNode kgBmr = get("/api/v1/stats/explain?figure=bmr.estimate&date=2026-08-08");
        api.patch("/api/v1/me", user.accessToken(), Map.of("bodyWeightUnit", "LB"));

        // The same trend, in lb: the figure, its steps, its readings and the words (FR-MEAS-02).
        JsonNode trend = get("/api/v1/stats/explain?figure=weight.trend&date=2026-03-15");
        assertThat(trend.get("unit").stringValue()).isEqualTo("lb");
        assertThat(trend.get("value").doubleValue())
                .isCloseTo(kgTrend.get("value").doubleValue() / 0.45359237, within(0.01));
        assertThat(trend.get("steps").findValuesAsString("unit")).contains("lb").doesNotContain("kg");
        assertThat(trend.get("inputs").get(0).get("weighIn").doubleValue())
                .isCloseTo(kgTrend.get("inputs").get(0).get("weighIn").doubleValue() / 0.45359237, within(0.01));
        assertThat(trend.get("summary").stringValue()).endsWith(" lb.");

        // Resting burn: worked out in kg, the same figure, its weights and words in lb.
        JsonNode bmr = get("/api/v1/stats/explain?figure=bmr.estimate&date=2026-08-08");
        assertThat(bmr.get("value").doubleValue()).isEqualTo(kgBmr.get("value").doubleValue());
        assertThat(bmr.get("worked").stringValue()).contains(" lb ÷ ").doesNotContain(" kg");
        assertThat(bmr.get("bmr").get("weightChange").doubleValue())
                .isCloseTo(kgBmr.get("bmr").get("weightChange").doubleValue() / 0.45359237, within(0.01));
        assertThat(bmr.get("bmr").get("weighIns").get(0).get("kg").doubleValue())
                .isCloseTo(kgBmr.get("bmr").get("weighIns").get(0).get("kg").doubleValue() / 0.45359237, within(0.01));
        assertThat(bmr.get("steps").findValuesAsString("label")).contains("Energy in a pound");
        assertThat(bmr.get("steps").findValuesAsString("unit")).doesNotContain("kg");
        // The settings stay as they're set, in kg; the sheet's own words are in lb.
        assertThat(bmr.get("bmr").toString()).doesNotContain(" kg");
    }

    @Test
    void everyFigureSaysHowManyReadingsStandBehindIt() {
        JsonNode stat = get("/api/v1/stats?metric=intake.kcal&window=range:2026-02-01..2026-02-28&aggregation=mean");
        assertThat(stat.get("confidence").get("tier").stringValue()).isEqualTo("FIRM");
        assertThat(stat.get("confidence").get("readings").intValue())
                .isEqualTo(stat.get("daysUsed").intValue());
        assertThat(stat.get("confidence").get("noun").stringValue()).isEqualTo("logged days");

        JsonNode trend = get("/api/v1/trends?metric=weight.trend&window=range:2026-03-01..2026-03-07");
        int weighIns = 0;
        for (JsonNode day : trend.get("series")) {
            weighIns += day.get("value").isNull() ? 0 : 1;
        }
        assertThat(weighIns).isPositive();
        assertThat(trend.get("confidence").get("readings").intValue()).isEqualTo(weighIns);
        assertThat(trend.get("confidence").get("note").stringValue()).contains("weigh-in");
        assertThat(trend.get("restartedOn").isNull()).isTrue();
    }

    @Test
    void aTrendWithLowsAndSlope() {
        JsonNode trend = get("/api/v1/trends?metric=measurement.waist&window=range:2025-12-13..2026-08-08");

        assertThat(trend.get("unit").stringValue()).isEqualTo("cm");
        assertThat(trend.get("change").doubleValue()).isLessThan(-6);
        assertThat(trend.get("slopePerWeek").doubleValue()).isNegative();
        assertThat(trend.get("lowest").doubleValue())
                .isLessThan(trend.get("highest").doubleValue());
    }

    @Test
    void todaysMetricTilesInOneCall() {
        JsonNode tiles = get("/api/v1/stats/days/2026-08-08/tiles"
                        + "?metrics=measurement.weight,intake.kcal,sleep.duration,nonsense,weight.trend,intake.kcal")
                .get("tiles");

        assertThat(tiles.findValuesAsString("metric"))
                .containsExactly("measurement.weight", "intake.kcal", "sleep.duration");
        JsonNode weight = tiles.get(0);
        assertThat(weight.get("unit").stringValue()).isEqualTo("kg");
        assertThat(weight.get("value").isNull()).isFalse();
        assertThat(weight.get("trend").doubleValue()).isCloseTo(84.4, within(1.2));
        assertThat(weight.get("average7").isNull()).isTrue();
        JsonNode intake = tiles.get(1);
        assertThat(intake.get("label").stringValue()).isEqualTo("Energy in");
        assertThat(intake.get("value").doubleValue()).isEqualTo(2371);
        assertThat(intake.get("average7").doubleValue()).isBetween(1000.0, 4000.0);
        assertThat(intake.get("trend").isNull()).isTrue();
        JsonNode sleep = tiles.get(2);
        assertThat(sleep.get("value").isNull()).isTrue();
        assertThat(sleep.get("average7").isNull()).isTrue();
    }

    @Test
    void onlyMetricsWithDataAreListed() {
        JsonNode found = get("/api/v1/trends/with-data?window=range:2026-02-01..2026-02-28"
                + "&metrics=intake.kcal,measurement.weight,sleep.duration,measurement.never,nonsense");

        assertThat(found.get("window").get("days").intValue()).isEqualTo(28);
        assertThat(found.get("metrics").findValuesAsString("metric"))
                .containsExactly("intake.kcal", "measurement.weight");
        assertThat(found.get("metrics").get(0).get("days").intValue()).isBetween(20, 28);

        JsonNode future = get("/api/v1/trends/with-data?window=range:2030-01-01..2030-01-31&metrics=intake.kcal");
        assertThat(future.get("metrics")).isEmpty();
    }

    @Test
    void changingAParameterRecalculatesEverything() {
        JsonNode before = get("/api/v1/stats/days/2026-08-08");
        // Days that say something far from the figure count in full again, so the sparse last weeks
        // drag it down.
        api.patch("/api/v1/settings", user.accessToken(), Map.of("bmr.holdToBand", false));
        JsonNode after = get("/api/v1/stats/days/2026-08-08");

        assertThat(after.get("paramsHash").stringValue())
                .isNotEqualTo(before.get("paramsHash").stringValue());
        assertThat(after.get("estimatedBmr").get("value").doubleValue())
                .isLessThan(before.get("estimatedBmr").get("value").doubleValue() - 100);
    }

    private JsonNode get(String path) {
        return api.body(api.get(path, user.accessToken()));
    }
}
