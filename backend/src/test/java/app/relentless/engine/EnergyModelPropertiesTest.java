package app.relentless.engine;

import static app.relentless.engine.Days.day;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.user.Sex;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;

/** Properties that hold for any data and any settings in range (SPEC §5.7). */
class EnergyModelPropertiesTest {

    private static final int SPAN = 80;
    private static final BodyProfile PROFILE = new BodyProfile(LocalDate.of(1980, 5, 1), Sex.MALE, 182.0);
    private final EnergyModel model = EnergyModel.standard();

    @Property(tries = 300)
    void addingAnUnloggedDayNeverChangesAnything(
            @ForAll("inputs") EngineInputs inputs,
            @ForAll("params") EngineParams params,
            @ForAll @IntRange(min = -30, max = SPAN + 30) int offset) {
        LocalDate date = day(offset);
        boolean taken = inputs.days().stream().anyMatch(d -> d.date().equals(date));
        if (taken) {
            return;
        }
        List<DayInput> more = new ArrayList<>(inputs.days());
        more.add(DayInput.unlogged(date));

        Timeline before = model.run(inputs, params, day(SPAN));
        Timeline after = model.run(new EngineInputs(more, inputs.weighIns(), inputs.profile()), params, day(SPAN));

        assertThat(after.days()).isEqualTo(before.days());
    }

    @Property(tries = 300)
    void coverageAndLambdaStayBetweenZeroAndOne(
            @ForAll("inputs") EngineInputs inputs, @ForAll("params") EngineParams params) {
        for (DayResult day : model.run(inputs, params, day(SPAN)).days().values()) {
            assertThat(day.bmr().coverage()).isBetween(0.0, 1.0);
            assertThat(day.bmr().lambda()).isBetween(0.0, 1.0);
            ProvenanceMix mix = day.bmr().mix();
            if (!mix.isEmpty()) {
                assertThat(mix.total()).isCloseTo(1.0, org.assertj.core.api.Assertions.within(1e-9));
            }
        }
    }

    @Property(tries = 300)
    void theEstimateNeverLeavesTheRangeOfTheStartingFigureAndTheSums(
            @ForAll("inputs") EngineInputs inputs, @ForAll("params") EngineParams params) {
        double low = Double.POSITIVE_INFINITY;
        double high = Double.NEGATIVE_INFINITY;
        for (DayResult day : model.run(inputs, params, day(SPAN)).days().values()) {
            BmrPoint point = day.bmr();
            // What a day can move the figure towards: for windowed the raw value, for evidence the sum.
            Double towards = point.weightSource() == BmrPoint.WeightSource.TREND ? point.raw() : point.observed();
            for (Double value : new Double[] {
                towards, point.prior() == null ? null : point.prior().kcal()
            }) {
                if (value != null) {
                    low = Math.min(low, value);
                    high = Math.max(high, value);
                }
            }
            if (point.estimate() != null) {
                assertThat(point.estimate()).isBetween(low - 1e-6, high + 1e-6);
            }
        }
    }

    @Property(tries = 300)
    void windowedWithFullTrustedCoverageTakesTheSumAsItsRawValue(
            @ForAll("inputs") EngineInputs inputs, @ForAll("params") EngineParams params) {
        EngineParams windowed = params.with(Map.of("bmr.method", "windowed"));
        for (DayResult day : model.run(inputs, windowed, day(SPAN)).days().values()) {
            BmrPoint point = day.bmr();
            if (point.observed() != null && point.coverage() >= windowed.bmrMinCoverage()) {
                assertThat(point.raw()).isCloseTo(point.observedUsed(), org.assertj.core.api.Assertions.within(1e-6));
            }
        }
    }

    @Property(tries = 300)
    void evidenceMovesTheFigureOnlyTowardsASumAndNeverPastIt(
            @ForAll("inputs") EngineInputs inputs, @ForAll("params") EngineParams params) {
        EngineParams evidence = params.with(Map.of("bmr.method", "evidence"));
        for (DayResult day : model.run(inputs, evidence, day(SPAN)).days().values()) {
            BmrPoint point = day.bmr();
            assertThat(point.weightSource()).isEqualTo(BmrPoint.WeightSource.WEIGH_INS);
            assertThat(point.raw()).isNull();
            if (point.observed() == null) {
                // No sum: the figure is what it was, and nothing was read from the weigh-ins.
                assertThat(point.estimate()).isEqualTo(point.previous());
                assertThat(point.lambda()).isZero();
                assertThat(point.held()).isFalse();
                continue;
            }
            assertThat(point.observedUsed()).isEqualTo(point.observed());
            assertThat(point.weighIns()).isGreaterThanOrEqualTo(2);
            assertThat(point.periodDays()).isPositive();
            assertThat(point.observedSd()).isPositive();
            if (point.previous() == null) {
                // No figure to weigh it against: the sum stands as the figure, or waits if it's loose.
                if (point.estimate() == null) {
                    assertThat(point.lambda()).isZero();
                } else {
                    assertThat(point.estimate()).isEqualTo(point.observed());
                }
            } else {
                assertThat(point.estimate())
                        .isBetween(
                                Math.min(point.previous(), point.observed()) - 1e-6,
                                Math.max(point.previous(), point.observed()) + 1e-6);
            }
        }
    }

    @Property(tries = 300)
    void evidenceIsNeverLessSureThanItsStartingFigure(
            @ForAll("inputs") EngineInputs inputs, @ForAll("params") EngineParams params) {
        EngineParams evidence = params.with(Map.of("bmr.method", "evidence"));
        boolean established = false;
        for (DayResult day : model.run(inputs, evidence, day(SPAN)).days().values()) {
            BmrPoint point = day.bmr();
            if (point.estimate() == null) {
                assertThat(point.estimateSd()).isNull();
                assertThat(point.confidence()).isNull();
                assertThat(point.established()).isFalse();
                continue;
            }
            assertThat(point.estimateSd()).isNotNegative();
            assertThat(point.confidence()).isNotNull();
            if (point.prior() != null) {
                double start = point.prior().kcal() * evidence.bmrStartSpreadPct() / 100;
                assertThat(point.estimateSd()).isLessThanOrEqualTo(start + 1e-6);
            }
            // It leans on the starting figure only until it has been an early read. Once it has, it's
            // the person's own for good, and a figure that isn't a starting figure has been checked.
            assertThat(point.leaningOnPrior())
                    .isEqualTo(point.confidence() == BmrPoint.Confidence.STARTING && !point.established());
            if (point.confidence() != BmrPoint.Confidence.STARTING) {
                assertThat(point.established()).isTrue();
                assertThat(point.checked()).isNotNull();
            }
            established |= point.established();
            assertThat(point.established()).isEqualTo(established);
            // The day it was last checked is never ahead of the day.
            if (point.checked() != null) {
                assertThat(point.checked()).isBeforeOrEqualTo(point.date());
            }
            // A sum counts only for days it adds, and never for more than its period holds.
            assertThat(point.freshDays()).isBetween(0, point.periodDays() == null ? 0 : point.periodDays());
            if (point.freshDays() == 0 && point.prior() != null) {
                assertThat(point.lambda()).isZero();
            }
        }
    }

    @Property(tries = 200)
    void evidenceNeverReadsDaysFilledInLater(@ForAll("inputs") EngineInputs inputs) {
        // Whatever a filled-in day says it was, the figure is the same with those days left out.
        List<DayInput> without =
                inputs.days().stream().filter(d -> !whollyFilledInLater(d)).toList();
        EngineParams params = TestParams.with("bmr.startKcal", 2000);
        Timeline all = model.run(inputs, params, day(SPAN));
        Timeline logged = model.run(new EngineInputs(without, inputs.weighIns(), inputs.profile()), params, day(SPAN));
        for (LocalDate date : logged.days().keySet()) {
            assertThat(all.on(date).bmr().estimate())
                    .isEqualTo(logged.on(date).bmr().estimate());
        }
    }

    @Property(tries = 300)
    void theTrendStaysWithinTheReadingsSoFar(
            @ForAll("inputs") EngineInputs inputs, @ForAll("params") EngineParams params) {
        double low = Double.POSITIVE_INFINITY;
        double high = Double.NEGATIVE_INFINITY;
        for (DayResult day : model.run(inputs, params, day(SPAN)).days().values()) {
            if (day.weighIn() != null) {
                low = Math.min(low, day.weighIn());
                high = Math.max(high, day.weighIn());
            }
            if (day.trendWeight() != null) {
                assertThat(day.trendWeight()).isBetween(low - 1e-9, high + 1e-9);
            }
        }
    }

    @Property(tries = 200)
    void moreReconstructedWeightNeverLowersCoverage(@ForAll("inputs") EngineInputs inputs) {
        EngineParams low = TestParams.with("bmr.method", "windowed", "bmr.weightReconstructed", 0.2);
        EngineParams high = TestParams.with("bmr.method", "windowed", "bmr.weightReconstructed", 0.9);
        Timeline lower = model.run(inputs, low, day(SPAN));
        Timeline higher = model.run(inputs, high, day(SPAN));
        for (LocalDate date : lower.days().keySet()) {
            assertThat(higher.on(date).bmr().coverage())
                    .isGreaterThanOrEqualTo(lower.on(date).bmr().coverage() - 1e-12);
        }
    }

    @Provide
    Arbitrary<EngineInputs> inputs() {
        Arbitrary<DayInput> dayInput = Combinators.combine(
                        Arbitraries.integers().between(0, SPAN),
                        Arbitraries.of(DayStatus.values()),
                        Arbitraries.doubles().between(0, 5000).injectNull(0.1),
                        Arbitraries.of(Provenance.values()),
                        Arbitraries.doubles().between(0, 2000).injectNull(0.3),
                        Arbitraries.doubles().between(0, 2000).injectNull(0.5))
                .as((n, status, intake, provenance, device, logged) -> new DayInput(
                        day(n),
                        status,
                        status == DayStatus.UNLOGGED ? null : intake,
                        intake == null || status == DayStatus.UNLOGGED
                                ? ProvenanceMix.NONE
                                : ProvenanceMix.of(provenance, intake),
                        device,
                        logged));
        Arbitrary<List<DayInput>> days = dayInput.list().ofMaxSize(SPAN).uniqueElements(DayInput::date);
        Arbitrary<Reading> reading = Combinators.combine(
                        Arbitraries.integers().between(0, SPAN),
                        Arbitraries.doubles().between(60, 150),
                        Arbitraries.integers().between(0, 1))
                .as((n, kg, group) -> new Reading(day(n), null, kg, group, Provenance.PRECISE));
        Arbitrary<BodyProfile> profile = Arbitraries.of(PROFILE, BodyProfile.UNKNOWN);
        return Combinators.combine(days, reading.list().ofMaxSize(SPAN), profile)
                .as(EngineInputs::new);
    }

    @Provide
    Arbitrary<EngineParams> params() {
        Arbitrary<Map<String, Object>> evidence = Combinators.combine(
                        Arbitraries.of("evidence", "windowed"),
                        Arbitraries.doubles().between(0.1, 3),
                        Arbitraries.doubles().between(0, 300),
                        Arbitraries.doubles().between(2, 50),
                        Arbitraries.doubles().between(0, 100),
                        Arbitraries.of(true, false))
                .as((method, swing, drift, spread, daySwing, hold) -> map(
                        "bmr.method", method,
                        "bmr.weighInSwingPct", swing,
                        "bmr.driftPerWeek", drift,
                        "bmr.startSpreadPct", spread,
                        "bmr.daySwingPct", daySwing,
                        "bmr.holdToBand", hold));
        return Combinators.combine(
                        Arbitraries.of("ewma", "rollingMean"),
                        Arbitraries.doubles().between(0.01, 1),
                        Arbitraries.integers().between(7, 90),
                        Arbitraries.doubles().between(0, 1),
                        Arbitraries.doubles().between(0.01, 1),
                        Arbitraries.integers().between(800, 6000).injectNull(0.5),
                        Arbitraries.integers().between(1, 90),
                        Arbitraries.of("device", "logged", "deviceWhenAvailable", "added", "highest"))
                .as((method, alpha, window, minCoverage, beta, start, smoothing, source) -> map(
                        "trend.method", method,
                        "trend.weightAlpha", alpha,
                        "bmr.windowDays", window,
                        "bmr.minCoverage", minCoverage,
                        "bmr.smoothingBeta", beta,
                        "bmr.startKcal", start,
                        "energy.smoothingDays", smoothing,
                        "activity.activeKcalSource", source))
                .flatMap(base -> evidence.map(more -> {
                    Map<String, Object> all = new java.util.HashMap<>(base);
                    all.putAll(more);
                    return TestParams.defaults().with(all);
                }));
    }

    /** None of the day's intake was logged at the time. */
    private static boolean whollyFilledInLater(DayInput day) {
        ProvenanceMix mix = day.intakeMix();
        return mix.isEmpty() ? day.status() == DayStatus.RECONSTRUCTED : mix.precise() + mix.estimated() <= 0;
    }

    private static Map<String, Object> map(Object... keysAndValues) {
        Map<String, Object> map = new java.util.HashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }
}
