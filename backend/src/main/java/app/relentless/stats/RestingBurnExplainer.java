package app.relentless.stats;

import app.relentless.engine.BmrPoint;
import app.relentless.engine.BmrPoint.Confidence;
import app.relentless.engine.BmrPoint.FastChange;
import app.relentless.engine.BmrPoint.Gap;
import app.relentless.engine.BmrPoint.Plausibility;
import app.relentless.engine.BmrPoint.TrendCheck;
import app.relentless.engine.BmrPoint.WeightSource;
import app.relentless.engine.BodyProfile;
import app.relentless.engine.DayInput;
import app.relentless.engine.DayResult;
import app.relentless.engine.EnergyModel;
import app.relentless.engine.EngineParams;
import app.relentless.engine.EvidenceBmr;
import app.relentless.engine.Prior;
import app.relentless.engine.Reading;
import app.relentless.stats.ExplainApi.BmrHistoryDay;
import app.relentless.stats.ExplainApi.BmrLookBack;
import app.relentless.stats.ExplainApi.BmrWeighIn;
import app.relentless.stats.ExplainApi.BmrWorking;
import app.relentless.stats.ExplainApi.BreakdownPart;
import app.relentless.stats.ExplainApi.Explanation;
import app.relentless.stats.ExplainApi.InputDay;
import app.relentless.stats.ExplainApi.Step;
import app.relentless.stats.FigureConfidence.ConfidenceTier;
import app.relentless.stats.StatsApi.BmrConfidence;
import app.relentless.stats.StatsApi.Mix;
import app.relentless.stats.StatsApi.WindowView;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Show the working for resting burn (FR-TRD-06, SPEC §5.3). Everything on the sheet hangs off one
 * equation over the days between the weigh-ins used:
 *
 * <pre>
 * eaten − (resting + active) = weight change
 * </pre>
 *
 * Eaten, active and the weight change are recorded; resting is the number that makes it add up. The
 * sheet gives the figure with how much it can be leaned on, the reason in at most two short lines,
 * one thing to do next, and the full working behind them. The words are written here, once, so the
 * phone, the web and the coach all say the same thing.
 */
@Component
class RestingBurnExplainer {

    /** The numbers of days the working compares looking back, beside the user's own. */
    private static final List<Integer> LOOK_BACK = List.of(7, 14, 21, 28);

    /** Days of history the working draws. */
    private static final int HISTORY_DAYS = 28;

    /**
     * For the {@code windowed} method: a daily balance from the weight change at least this big
     * (about 0.45 kg a week) is fast enough to name as the likely cause when a sum is out of range.
     */
    private static final double FAST_CHANGE_KCAL = 500;

    /** With no starting figure: what the days say is loose when it may be out by more than this share of it. */
    private static final double LOOSE_OF_FIGURE = 0.3;

    /**
     * The smoothed weight is said to sit away from the weigh-ins when it's to one side of every one,
     * by this many of a weigh-in's usual swings or more on average (about 1% of body weight).
     */
    private static final double TREND_OFF_SWINGS = 2;

    /**
     * Looking back fewer days than this, with weigh-ins across all of them and a margin still too
     * wide, it's the look-back that's short: a week or two of weigh-ins can't pin a weight change.
     */
    private static final int ROOMY_LOOK_BACK = 21;

    /**
     * With one day in this many or more between the weigh-ins not logged, days that say something far
     * below the figure are put down to the days not logged first.
     */
    private static final int UNLOGGED_SHARE = 3;

    /** How many notes about the weigh-ins the sheet shows before the full working. */
    private static final int NOTES_UP_FRONT = 2;

    private static final List<String> SETTINGS = List.of(
            "bmr.method",
            "bmr.windowDays",
            "bmr.kcalPerKg",
            "bmr.weighInSwingPct",
            "bmr.daySwingPct",
            "bmr.fastestChangePct",
            "bmr.driftPerWeek",
            "bmr.startSpreadPct",
            "bmr.minCoverage",
            "bmr.weightEstimated",
            "bmr.weightReconstructed",
            "bmr.smoothingBeta",
            "bmr.startKcal",
            "bmr.priorFactor",
            "bmr.bandLow",
            "bmr.bandHigh",
            "bmr.holdToBand",
            "trend.method",
            "activity.activeKcalSource",
            "activity.kcalPerStepPerKg",
            "activity.kcalPerKmPerKg");

    private static final String WHAT_IT_IS = "Resting burn is what your body uses in a day apart from activity."
            + " It isn't measured. It's the number that makes your days add up: what you eat, less what you burn at"
            + " rest and through activity, is what your weight changes by.";

    private final SnapshotLoader loader;
    private final EnergyModel model;
    private final Clock clock;

    RestingBurnExplainer(SnapshotLoader loader, EnergyModel model, Clock clock) {
        this.loader = loader;
        this.model = model;
        this.clock = clock;
    }

    /** The settings the sheet lists: those the method in use reads. */
    List<String> settings(String method) {
        Set<String> unused = model.bmrSettingsUnusedBy(method);
        return SETTINGS.stream().filter(key -> !unused.contains(key)).toList();
    }

    /**
     * @param withLookBack whether to rerun the day looking back other numbers of days; the settings
     *     preview doesn't show them
     */
    Explanation explain(
            UUID userId, Snapshot snapshot, LocalDate day, Map<String, String> descriptions, boolean withLookBack) {
        DayResult result = snapshot.timeline().on(day);
        EngineParams p = snapshot.params();
        List<String> settings = settings(p.bmrMethod());
        if (result == null) {
            return Explainer.empty(
                    snapshot,
                    "bmr.estimate",
                    "Resting burn",
                    day,
                    "kcal",
                    descriptions,
                    settings,
                    "There's no resting burn yet. It starts with your first weigh-in"
                            + (hasProfile(snapshot.profile())
                                    ? ", which gives you a starting figure."
                                    : " once your profile has your height, date of birth and sex."));
        }
        BmrPoint b = result.bmr();
        boolean actuals = b.weightSource() == WeightSource.WEIGH_INS;
        Days days = Days.of(snapshot, b, p, day);
        Terms terms = Terms.of(b, p);
        String when = day.equals(snapshot.today()) ? "today" : "that day";
        List<String> why = actuals ? actualsWhy(b, terms, days, when) : windowedWhy(b, p, terms, days, when);
        List<String> aboutWeighIns = actuals ? weighInNotes(b, days) : List.of();
        Optional<String> aboutSmoothed = actuals ? smoothedNote(b, p) : Optional.empty();
        List<String> everyWeighInNote = new ArrayList<>(aboutWeighIns);
        aboutSmoothed.ifPresent(everyWeighInNote::add);
        // The sheet shows the first of them under the why; the rest wait in the full working. The
        // smoothed weight's is up front only when it's the one thing to say: beside a weigh-in left
        // out or a fast change, it's the lesser point, and those are often why it's behind.
        List<String> weighInNotes = aboutWeighIns.isEmpty()
                ? aboutSmoothed.stream().toList()
                : aboutWeighIns.subList(0, Math.min(NOTES_UP_FRONT, aboutWeighIns.size()));
        Optional<Suspect> suspect = actuals && b.observed() != null
                ? Suspect.among(days.weighIns(), b.weighInSwing(), b.held() || farOut(b))
                : Optional.empty();
        String next = actuals ? actualsNext(b, days, suspect) : windowedNext(b);

        List<String> dayNotes = actuals ? dayNotes(b, days) : List.of();
        List<String> notes = new ArrayList<>(everyWeighInNote);
        notes.addAll(dayNotes);
        if (actuals) {
            outsideRange(b).ifPresent(notes::add);
        } else {
            notes.addAll(windowedNotes(b, p, terms));
        }
        if (b.prior() == null) {
            notes.add(noStartingFigureNote(days));
        }

        List<BreakdownPart> parts = new ArrayList<>();
        double share = Explainer.share(snapshot, result, day, clock);
        if (share < 1 && b.estimate() != null) {
            // Today's card shows the resting burn so far (FR-TRD-08): it builds up evenly through the day.
            // In whole kcal, so the two parts add up to the day as it's shown.
            double wholeDay = whole(r(b.estimate()));
            double soFar = whole(r(b.estimate() * share));
            parts.add(new BreakdownPart(
                    "Burnt so far", Fmt.percent(share) + " of the day has gone", soFar, "kcal", 0, null));
            parts.add(new BreakdownPart("Still to come today", null, wholeDay - soFar, "kcal", 0, null));
            parts.add(new BreakdownPart("Whole day", "Your resting burn for a full day", wholeDay, "kcal", 0, null));
        }
        List<BmrLookBack> lookBack = withLookBack ? lookBack(userId, snapshot, day) : List.of();
        return new Explanation(
                "bmr.estimate",
                "Resting burn",
                day,
                r(b.estimate()),
                "kcal",
                actuals ? actualsFormula(p) : WINDOWED_FORMULA,
                String.join("\n", actuals ? actualsWorked(b, p, terms) : windowedWorked(b, p, terms)),
                actuals ? actualsSteps(b, p, terms) : windowedSteps(b, p, terms),
                new WindowView("last:" + b.windowDays() + "@" + day, b.windowFrom(), day, b.windowDays()),
                StatsApi.round(b.coverage(), 3),
                Mix.of(b.mix()),
                b.daysUsed(),
                days.inputs(),
                Explainer.settings(p, descriptions, settings),
                WHAT_IT_IS + " " + String.join(" ", why),
                notes,
                EngineSettings.hash(p),
                parts,
                working(
                        snapshot,
                        b,
                        p,
                        terms,
                        day,
                        days,
                        why,
                        next,
                        weighInNotes,
                        dayNotes,
                        suspect.map(Suspect::weighIn).orElse(null),
                        lookBack));
    }

    // ---- What the app draws ----

    private static BmrWorking working(
            Snapshot snapshot,
            BmrPoint b,
            EngineParams p,
            Terms terms,
            LocalDate day,
            Days days,
            List<String> why,
            String next,
            List<String> weighInNotes,
            List<String> dayNotes,
            BmrWeighIn toCheck,
            List<BmrLookBack> lookBack) {
        List<BmrHistoryDay> history = new ArrayList<>();
        for (LocalDate d = day.minusDays(HISTORY_DAYS - 1L); !d.isAfter(day); d = d.plusDays(1)) {
            DayResult result = snapshot.timeline().on(d);
            if (result == null || result.bmr() == null || result.bmr().estimate() == null) {
                continue;
            }
            BmrPoint point = result.bmr();
            history.add(new BmrHistoryDay(d, r(point.estimate()), r(point.estimateSd()), point.held()));
        }
        boolean actuals = b.weightSource() == WeightSource.WEIGH_INS;
        Prior prior = b.prior();
        BmrConfidence confidence = BmrConfidence.of(b.confidence());
        return new BmrWorking(
                p.bmrMethod(),
                confidence,
                confidence == null ? null : confidence.label(),
                plusMinus(b.estimateSd()),
                flag(b),
                why,
                next,
                weighInNotes,
                dayNotes,
                marginNote(b),
                b.periodFrom(),
                b.periodTo(),
                b.periodDays(),
                b.daysUsed(),
                days.filledLater(),
                actuals,
                days.weighIns(),
                days.leftOut(),
                toCheck,
                terms.eaten(),
                terms.active(),
                Explainer.r2(b.weightStart()),
                Explainer.r2(b.weightEnd()),
                Explainer.r2(b.weightChange()),
                p.bmrKcalPerKg(),
                terms.change(),
                terms.resting(),
                plusMinus(b.observedSd()),
                terms.used(),
                b.held(),
                loose(b),
                b.gap() == Gap.NONE ? null : gapText(b.gap(), actuals),
                r(b.previous()),
                plusMinus(previousSd(b)),
                StatsApi.round(actuals ? b.lambda() : p.bmrSmoothingBeta(), 3),
                r(b.estimate()),
                prior == null ? null : r(prior.kcal()),
                prior != null && prior.source() == Prior.Source.MIFFLIN_ST_JEOR,
                r(b.bandLow()),
                r(b.bandHigh()),
                StatsApi.round(b.coverage(), 3),
                p.bmrMinCoverage(),
                actuals && smoothedNote(b, p).isPresent(),
                r(b.raw()),
                history,
                lookBack);
    }

    /**
     * The day worked out looking back other numbers of days: the user's own, and {@link #LOOK_BACK}.
     * Each is a full rerun with only {@code bmr.windowDays} changed, so the weight change is measured
     * over those days, not scaled.
     */
    private List<BmrLookBack> lookBack(UUID userId, Snapshot snapshot, LocalDate day) {
        int yours = snapshot.params().bmrWindowDays();
        TreeSet<Integer> lengths = new TreeSet<>(LOOK_BACK);
        lengths.add(yours);
        List<BmrLookBack> out = new ArrayList<>();
        for (int n : lengths) {
            Snapshot run = n == yours ? snapshot : loader.load(userId, Map.of("bmr.windowDays", n));
            DayResult result = run.timeline().on(day);
            BmrPoint point = result == null ? null : result.bmr();
            BmrConfidence confidence = point == null ? null : BmrConfidence.of(point.confidence());
            out.add(new BmrLookBack(
                    n,
                    n == yours,
                    point == null ? null : Terms.of(point, run.params()).resting(),
                    point == null ? null : plusMinus(point.observedSd()),
                    point == null ? null : r(point.estimate()),
                    point == null ? null : plusMinus(point.estimateSd()),
                    confidence == null ? null : confidence.label()));
        }
        return out;
    }

    /**
     * The equation's terms as every screen shows them, in whole kcal a day, so that the sheet's sum
     * always adds up and can be checked from the numbers on it. Eaten and active are rounded; the
     * weight change is worked from the kilos as they're shown, to a hundredth; and resting is what's
     * left. Each rounded on its own, the four could all be right and still not add up. Resting can
     * sit a few kcal from the engine's own sum this way, a small fraction of its margin.
     *
     * @param eaten eaten, the mean of the days that count; null with none
     * @param active active burn over the same days
     * @param change the weight change, positive when weight rose
     * @param resting what's left: the period's sum; null when it can't be done
     * @param used the sum as it counts: the same, unless the method held it to the expected range
     */
    private record Terms(Double eaten, Double active, Double change, Double resting, Double used) {

        static Terms of(BmrPoint b, EngineParams p) {
            Double eaten = whole(b.meanIntake());
            Double active = whole(b.meanActive());
            Double change = change(b, p);
            Double resting = b.observed() == null ? null : Double.valueOf(eaten - active - change);
            boolean asItIs = b.observed() != null && b.observed().equals(b.observedUsed());
            return new Terms(eaten, active, change, resting, asItIs ? resting : whole(b.observedUsed()));
        }

        /** The weight change as kcal a day, from the kilos as the sheet shows them. */
        private static Double change(BmrPoint b, EngineParams p) {
            if (b.impliedBalance() == null || b.weightChange() == null || b.periodDays() == null) {
                return whole(b.impliedBalance());
            }
            return BigDecimal.valueOf(Explainer.r2(b.weightChange()))
                    .multiply(BigDecimal.valueOf(p.bmrKcalPerKg()))
                    .divide(BigDecimal.valueOf(b.periodDays()), 0, RoundingMode.HALF_UP)
                    .doubleValue();
        }
    }

    /** To the nearest whole number, a half away from zero, as the phone and the web round. */
    private static Double whole(Double value) {
        return value == null
                ? null
                : Double.valueOf(BigDecimal.valueOf(value)
                        .setScale(0, RoundingMode.HALF_UP)
                        .doubleValue());
    }

    /**
     * The days behind the figure: every day it looks back over, and for a method that reads actual
     * weigh-ins, back to the first weigh-in used when that's earlier.
     *
     * @param inputs each day, with what it counted for
     * @param filledLater days between the weigh-ins whose intake was filled in later, so they don't
     *     count
     * @param weighIns the weigh-ins the weight change is read from
     * @param slips weigh-ins in those days left out as slips: too far from the others to be a weight
     * @param strays weigh-ins left out as strays: out of line with the ones either side
     * @param weighedBefore whether there's any measured weigh-in up to the day
     * @param profileComplete whether the profile has what a starting figure is worked out from, so
     *     only a weight can be missing
     */
    private record Days(
            List<InputDay> inputs,
            int filledLater,
            List<BmrWeighIn> weighIns,
            List<BmrWeighIn> slips,
            List<StrayWeighIn> strays,
            boolean weighedBefore,
            boolean profileComplete) {

        /** Every weigh-in left out, oldest first. */
        List<BmrWeighIn> leftOut() {
            List<BmrWeighIn> out = new ArrayList<>(slips);
            strays.forEach(stray -> out.add(stray.weighIn()));
            out.sort(Comparator.comparing(BmrWeighIn::date));
            return out;
        }

        static Days of(Snapshot snapshot, BmrPoint b, EngineParams p, LocalDate day) {
            boolean actuals = b.weightSource() == WeightSource.WEIGH_INS;
            LocalDate first =
                    b.periodFrom() != null && b.periodFrom().isBefore(b.windowFrom()) ? b.periodFrom() : b.windowFrom();
            List<InputDay> inputs = new ArrayList<>();
            int filledLater = 0;
            for (LocalDate d = first; !d.isAfter(day); d = d.plusDays(1)) {
                DayInput input = snapshot.inputs().get(d);
                DayResult dayResult = snapshot.timeline().on(d);
                boolean between = b.periodFrom() != null && !d.isBefore(b.periodFrom()) && d.isBefore(b.periodTo());
                double w;
                if (input == null) {
                    w = 0;
                } else if (actuals) {
                    w = between ? input.evidenceWeight(p) : 0;
                    filledLater += between && input.intakeComplete() && w <= 0 ? 1 : 0;
                } else {
                    w = input.weight(p);
                }
                inputs.add(new InputDay(
                        d,
                        snapshot.status(d),
                        null,
                        input == null ? null : r(input.intake()),
                        input == null ? null : r(input.activeKcal(p)),
                        dayResult == null ? null : dayResult.weighIn(),
                        dayResult == null ? null : r(dayResult.trendWeight()),
                        r(w),
                        w > 0,
                        input == null
                                ? "nothing logged"
                                : input.intake() == null ? "no food logged" : Explainer.source(input.dayMix())));
            }
            NavigableMap<LocalDate, Reading> measured = EnergyModel.measured(snapshot.readings(SnapshotLoader.WEIGHT));
            boolean weighedBefore = measured.floorKey(day) != null;
            boolean profileComplete = hasProfile(snapshot.profile());
            if (actuals) {
                EvidenceBmr.WeighIns read = EvidenceBmr.weighIns(measured, day, p);
                return new Days(
                        inputs,
                        filledLater,
                        points(read.used()),
                        points(read.slips()),
                        read.strays().stream()
                                .map(stray -> new StrayWeighIn(point(stray.reading()), stray.off()))
                                .toList(),
                        weighedBefore,
                        profileComplete);
            }
            // Every weigh-in over the days the smoothed weight's change is read across, which start a
            // day before the days it looks back over.
            List<BmrWeighIn> behindTheChange = new ArrayList<>();
            for (LocalDate d = first; !d.isAfter(day); d = d.plusDays(1)) {
                DayResult result = snapshot.timeline().on(d);
                if (result != null && result.weighIn() != null) {
                    behindTheChange.add(new BmrWeighIn(d, StatsApi.round(result.weighIn(), 2)));
                }
            }
            return new Days(inputs, filledLater, behindTheChange, List.of(), List.of(), weighedBefore, profileComplete);
        }

        private static List<BmrWeighIn> points(List<Reading> readings) {
            return readings.stream().map(Days::point).toList();
        }

        private static BmrWeighIn point(Reading reading) {
            return new BmrWeighIn(reading.date(), StatsApi.round(reading.value(), 2));
        }
    }

    /**
     * A weigh-in left out as a stray.
     *
     * @param off how far it sits from the middle of the weigh-ins either side, kg: positive above
     */
    private record StrayWeighIn(BmrWeighIn weighIn, double off) {}

    // ---- The default method: actual weigh-ins and days logged at the time ----

    /** Why the figure is what it is, in at most two short lines: what the days say, then what that does to it. */
    private static List<String> actualsWhy(BmrPoint b, Terms terms, Days days, String when) {
        if (b.observed() == null) {
            return List.of(noSumLine(b, days), standsLine(b, days));
        }
        boolean wide = loose(b);
        String first = says(b, terms, days, wide) + ", give or take " + give(b.observedSd()) + ".";
        if (b.estimate() == null) {
            return List.of(
                    first, "That's too wide to stand as your figure, and there's no starting figure to fall back on.");
        }
        if (b.previous() == null) {
            return List.of(first, "With no starting figure to weigh it against, it's your figure for now.");
        }
        // As the two are shown, so it never reads "went from 1,812 to 1,812".
        boolean stays = Fmt.kcal(b.previous()).equals(Fmt.kcal(b.estimate()));
        String move = stays
                ? when + " it stays at " + Fmt.kcal(b.estimate())
                : when + " it went from " + Fmt.kcal(b.previous()) + " to " + Fmt.kcal(b.estimate());
        if (b.held()) {
            return List.of(first, "That's too far from your figure to be right, so it hardly counts: " + move + ".");
        }
        if (farOut(b)) {
            return List.of(first, "That's a long way from your figure, so it counts for less: " + move + ".");
        }
        Optional<String> outside = sumOutsideRange(b);
        if (outside.isPresent()) {
            return List.of(first, outside.get());
        }
        // While it's an early read, the figure is still mostly the starting figure, so that's named as
        // where it's coming from.
        boolean early = b.confidence() == Confidence.EARLY && b.prior() != null;
        boolean inLine = inLine(b);
        // Few logged days are said to hold it back only when they'd otherwise move it: not when they agree.
        boolean fewDays = fewDays(b) && !inLine;
        if (wide || fewDays || (stays && !inLine)) {
            // Where the figure is still coming from: the starting figure, or the days before these
            // that pinned it, which is why it can be firm when these days aren't.
            String far = stays ? "" : " far";
            return List.of(
                    first,
                    (fewDays ? "That's too few logged days to move it" : "That's too wide to move it") + far
                            + (early ? " from your starting figure yet: " : " from where your earlier data put it: ")
                            + move + ".");
        }
        if (inLine) {
            return List.of(first, "That's in line with your figure: " + move + ".");
        }
        return List.of(
                first,
                (early
                                ? "It's moving there from your starting figure, a little each day: "
                                : "Your figure moves a little towards that each day: ")
                        + move + ".");
    }

    /**
     * What the period's days put resting burn at, up to the number. It leads with what limits it: few
     * of the days logged, or (when the margin is wide) weigh-ins close together. A margin that's wide
     * because the weight changed fast has its own note, so the line stays plain.
     */
    private static String says(BmrPoint b, Terms terms, Days days, boolean wide) {
        int span = b.periodDays();
        int logged = b.daysUsed();
        String at = " it at " + Fmt.kcal(terms.resting());
        if (daysLead(b) || (!wide && logged < span)) {
            String were = days.filledLater() > 0
                    ? (logged == 1 ? "was" : "were") + " logged at the time"
                    : (logged == 1 ? "is" : "are") + " logged";
            // "Only" when the days not logged are what the margin mostly comes from.
            return (fewDays(b) ? "Only " : "") + logged + " of the " + span + " days between your weigh-ins " + were
                    + ", which puts" + at;
        }
        String apart = span == 1 ? "a day" : span + " days";
        if (wide && !fastLeads(b)) {
            return (b.weighIns() == 2
                            ? "Your 2 weigh-ins are only " + apart + " apart"
                            : "Your " + b.weighIns() + " weigh-ins span only " + apart)
                    + ", and put" + at;
        }
        return "Your weigh-ins and logged days from " + Fmt.dayOfMonth(b.periodFrom()) + " to "
                + Fmt.dayOfMonth(b.periodTo()) + " put" + at;
    }

    /** Whether the margin comes more from days not logged than from the weigh-ins or a fast change. */
    private static boolean daysLead(BmrPoint b) {
        return part(b.observedSdDays()) > part(b.observedSdWeighIns())
                && part(b.observedSdDays()) >= part(b.observedSdFast());
    }

    /** Whether it comes most from a weight change faster than fat alone goes. */
    private static boolean fastLeads(BmrPoint b) {
        return part(b.observedSdFast()) > part(b.observedSdWeighIns())
                && part(b.observedSdFast()) > part(b.observedSdDays());
    }

    private static double part(Double sd) {
        return sd == null ? 0 : sd;
    }

    /** Whether under half the days between the weigh-ins are logged, and that's what the margin mostly comes from. */
    private static boolean fewDays(BmrPoint b) {
        return daysLead(b) && b.periodDays() != null && b.daysUsed() * 2 < b.periodDays();
    }

    /** Whether what the days say is within the figure's own margin of it. */
    private static boolean inLine(BmrPoint b) {
        Double before = previousSd(b);
        return before != null && Math.abs(b.observed() - b.previous()) <= before;
    }

    /**
     * The share the sum would have taken on its margin alone, before any cut for being far from the
     * figure; null with no figure to move.
     */
    private static Double uncutShare(BmrPoint b) {
        Double before = previousSd(b);
        if (before == null || b.observedSd() == null || b.periodDays() == null) {
            return null;
        }
        double noise = b.observedSd() * b.observedSd() * b.periodDays();
        return before * before / (before * before + noise);
    }

    /** Whether the sum was far enough from the figure for its share to be cut ({@link EvidenceBmr#FADE_SDS}). */
    private static boolean farOut(BmrPoint b) {
        Double uncut = uncutShare(b);
        return uncut != null && b.lambda() < uncut * (1 - 1e-9);
    }

    /**
     * Said in place of how the figure moved when the figure is outside the expected range and what the
     * days say is too: the range is what the reader needs first.
     */
    private static Optional<String> sumOutsideRange(BmrPoint b) {
        boolean below = b.plausibility() == Plausibility.BELOW_BAND && b.observed() < b.bandLow();
        boolean above = b.plausibility() == Plausibility.ABOVE_BAND && b.observed() > b.bandHigh();
        if (!below && !above) {
            return Optional.empty();
        }
        return Optional.of("That's " + (below ? "below" : "above") + " the range expected for you ("
                + Fmt.kcal(b.bandLow()) + " to " + Fmt.kcal(b.bandHigh()) + "), which usually means "
                + (below ? "food that wasn't logged." : "activity that wasn't logged."));
    }

    private static String noSumLine(BmrPoint b, Days days) {
        return switch (b.gap()) {
            case ONE_WEIGH_IN -> "One weigh-in so far, and it takes two to see your weight change.";
            case NO_COMPLETE_DAYS ->
                days.filledLater() > 0
                        ? "The days between your weigh-ins were filled in later, so there's nothing logged at the time"
                                + " to work it out from."
                        : "No food is logged between your weigh-ins, so there's nothing to work it out from.";
            default ->
                days.weighedBefore()
                        ? "No weigh-ins in the last " + b.windowDays()
                                + " days, so there's no weight change to work it out from."
                        : "No weigh-ins yet, so there's no weight change to work it out from.";
        };
    }

    /** Where the figure stands with nothing to move it. */
    private static String standsLine(BmrPoint b, Days days) {
        if (b.estimate() == null) {
            return days.profileComplete() && !days.weighedBefore()
                    ? "There's no figure yet: a starting figure needs your weight."
                    : "There's no figure yet, and no starting figure to stand in for one.";
        }
        if (b.confidence() != Confidence.STARTING) {
            return "It stays at " + Fmt.kcal(b.estimate()) + ", where your earlier weigh-ins and logged days left it.";
        }
        return b.prior() != null && b.prior().source() == Prior.Source.MIFFLIN_ST_JEOR
                ? "For now it's your starting figure, worked out from your height, weight, age and sex."
                : "For now it's the starting figure you set.";
    }

    private static final String ADD_PROFILE = "Add your height, date of birth and sex to your profile";

    /**
     * The one thing to do next: what would fix or tighten the figure most, or that there's nothing to
     * do. A slip comes first, then a weigh-in out of line with the others, then anything flagged, then
     * whatever the figure is short of.
     */
    private static String actualsNext(BmrPoint b, Days days, Optional<Suspect> suspect) {
        if (!days.slips().isEmpty()) {
            BmrWeighIn slip = days.slips().getFirst();
            return "Correct or delete the weigh-in of " + Fmt.weighIn(slip.kg()) + " kg on "
                    + Fmt.dayOfMonth(slip.date()) + ".";
        }
        if (!days.strays().isEmpty()) {
            BmrWeighIn stray = days.strays().getFirst().weighIn();
            return "Check the weigh-in of " + Fmt.weighIn(stray.kg()) + " kg on " + Fmt.dayOfMonth(stray.date())
                    + ", and correct or delete it if it's wrong.";
        }
        if (suspect.isPresent()) {
            BmrWeighIn odd = suspect.get().weighIn();
            return "Check the weigh-in of " + Fmt.weighIn(odd.kg()) + " kg on " + Fmt.dayOfMonth(odd.date())
                    + ": it's " + Fmt.number(Math.abs(suspect.get().off()), 1) + " kg "
                    + (suspect.get().off() > 0 ? "above" : "below") + " the line through your others.";
        }
        if (b.held() || (b.observed() != null && b.estimate() != null && farOut(b))) {
            return farOutNext(b);
        }
        if (b.plausibility() == Plausibility.BELOW_BAND) {
            return "Check for days logged only in part, or activity counted twice.";
        }
        if (b.plausibility() == Plausibility.ABOVE_BAND) {
            return "Check for food logged twice, or activity that wasn't logged.";
        }
        if (b.observed() == null) {
            return noSumNext(b, days);
        }
        int span = b.periodDays();
        boolean daysShort = daysLead(b) && b.daysUsed() < span;
        boolean full = span >= b.windowDays() - 2;
        if (b.estimate() == null) {
            if (days.profileComplete()) {
                return "Keep weighing in and logging until they pin it.";
            }
            if (daysShort) {
                return ADD_PROFILE + " for a starting figure, or log your food on more days from here on.";
            }
            return full
                    ? ADD_PROFILE + " for a starting figure: looking back " + b.windowDays()
                            + " days, your weigh-ins can't pin a figure on their own."
                    : ADD_PROFILE + " for a starting figure, or keep weighing in and logging until they pin it.";
        }
        if (daysShort) {
            return "Log your food on more days from here on: every logged day between your weigh-ins narrows it.";
        }
        if (fastLeads(b)) {
            return "Keep weighing in and logging: the days count in full once the fast change is behind the days"
                    + " it looks back over.";
        }
        if (loose(b)) {
            return full && b.windowDays() < ROOMY_LOOK_BACK
                    ? "To narrow it, look back over more than " + b.windowDays() + " days (in Calculations)."
                    : "Keep weighing in and logging: a longer run of weigh-ins narrows it.";
        }
        return b.confidence() == Confidence.FIRM
                ? "Nothing to do: it keeps itself up to date as you weigh in and log."
                : "Keep weighing in and logging: it firms up as the days add up.";
    }

    /**
     * What to do about days that say something far from the figure. A weight change too fast to be all
     * fat points at the weigh-ins, and water passes. Otherwise it's the logging first: what's logged
     * is too little (or too much) for what the weight did, and with many of the days not logged, the
     * days logged can't have been like the rest.
     */
    private static String farOutNext(BmrPoint b) {
        String dates = "from " + Fmt.dayOfMonth(b.periodFrom()) + " to " + Fmt.dayOfMonth(b.periodTo());
        if (fastChangeNote(b).isPresent()) {
            return "Check that your weigh-ins " + dates + " are right and from one scale. If so, there's nothing to"
                    + " do: water passes, and a real change brings your figure with it.";
        }
        boolean below = b.observed() < b.previous();
        int notLogged = b.periodDays() - b.daysUsed();
        if (below && notLogged * UNLOGGED_SHARE >= b.periodDays()) {
            return "The days you logged are too light for what your weight did. Log more of the days between your"
                    + " weigh-ins, the bigger ones too.";
        }
        return "Check for " + (below ? "meals" : "activity") + " not logged, or a weigh-in that's off, " + dates
                + ". If it's all right, there's nothing to do: a real change brings your figure with it.";
    }

    /** What to do when there's nothing to work the figure out from. */
    private static String noSumNext(BmrPoint b, Days days) {
        boolean noFigure = b.estimate() == null;
        boolean starting = b.confidence() == Confidence.STARTING;
        String profile = noFigure && !days.profileComplete() ? " " + ADD_PROFILE + " for a starting figure." : "";
        return switch (b.gap()) {
            case ONE_WEIGH_IN ->
                starting
                        ? "To check it against your own data, weigh in again in a few days and log what you eat until"
                                + " then."
                        : "Weigh in again in a few days, and log what you eat until then." + profile;
            case NO_COMPLETE_DAYS ->
                days.filledLater() > 0
                        ? "Log what you eat on the day from here on." + profile
                        : noFigure
                                ? "Log what you eat between your weigh-ins." + profile
                                : starting
                                        ? "Nothing you need to do: a starting figure is a fair estimate. Logging what you"
                                                + " eat between weigh-ins would check it against your own data."
                                        : "Nothing you need to do. Logging what you eat between weigh-ins would bring it"
                                                + " up to date.";
            default -> {
                if (days.weighedBefore()) {
                    yield "Weigh in: it picks up from your last weigh-in and the days logged since." + profile;
                }
                if (noFigure) {
                    yield days.profileComplete()
                            ? "Weigh in: one weigh-in gives you a starting figure, and a second a few days later starts"
                                    + " to check it."
                            : ADD_PROFILE + ", and weigh in: together they give you a starting figure.";
                }
                yield "To check it against your own data, weigh in a few days apart and log what you eat between.";
            }
        };
    }

    /**
     * A weigh-in to check: the one that sits furthest from the line through the others, when it's
     * further than their swing can explain and stands clear of the rest. One this far out tilts the
     * line, and the weight change with it.
     *
     * @param off how far it sits from that line, kg: positive above
     */
    private record Suspect(BmrWeighIn weighIn, double off) {

        /** Fewer than this and each one is as far from the others' line as the next, so none stands out. */
        private static final int READINGS = 4;

        /**
         * How many of a weigh-in's usual swings from the others' line it takes, when what the days say
         * is far from the figure: something is off, and this is the likeliest thing.
         */
        private static final double SWINGS_WHEN_FAR_OUT = 3;

        /** How many it takes with nothing else amiss. A day's water can be worth two or three. */
        private static final double SWINGS = 5;

        /** It has to be this many times further out than the next furthest. */
        private static final double CLEAR_OF_NEXT = 1.5;

        static Optional<Suspect> among(List<BmrWeighIn> used, Double swing, boolean farOut) {
            if (swing == null || swing <= 0 || used.size() < READINGS) {
                return Optional.empty();
            }
            Suspect worst = null;
            double worstScore = 0;
            double nextScore = 0;
            for (BmrWeighIn one : used) {
                double count = used.size() - 1.0;
                double meanT = 0;
                double meanW = 0;
                for (BmrWeighIn other : used) {
                    if (other != one) {
                        meanT += day(used, other);
                        meanW += other.kg();
                    }
                }
                meanT /= count;
                meanW /= count;
                double spreadT = 0;
                double together = 0;
                for (BmrWeighIn other : used) {
                    if (other != one) {
                        double t = day(used, other) - meanT;
                        spreadT += t * t;
                        together += t * (other.kg() - meanW);
                    }
                }
                double t = day(used, one) - meanT;
                double off = one.kg() - (meanW + together / spreadT * t);
                // How far a weigh-in usually sits from a line drawn through the others.
                double usual = swing * Math.sqrt(1 + 1 / count + t * t / spreadT);
                double score = Math.abs(off) / usual;
                if (score > worstScore) {
                    nextScore = worstScore;
                    worstScore = score;
                    worst = new Suspect(one, off);
                } else if (score > nextScore) {
                    nextScore = score;
                }
            }
            double swings = farOut ? SWINGS_WHEN_FAR_OUT : SWINGS;
            return worstScore > swings && worstScore >= CLEAR_OF_NEXT * nextScore
                    ? Optional.of(worst)
                    : Optional.empty();
        }

        private static long day(List<BmrWeighIn> used, BmrWeighIn one) {
            return ChronoUnit.DAYS.between(used.getFirst().date(), one.date());
        }
    }

    /**
     * What there is to say about the weigh-ins used: one left out as a slip, and a change too fast to
     * be all fat. A smoothed weight that disagrees with them has {@link #smoothedNote} to itself.
     */
    private static List<String> weighInNotes(BmrPoint b, Days days) {
        List<String> notes = new ArrayList<>();
        for (BmrWeighIn slip : days.slips()) {
            notes.add("The weigh-in of " + Fmt.weighIn(slip.kg()) + " kg on " + Fmt.dayOfMonth(slip.date())
                    + " is left out: it's too far from your others to be a weight.");
        }
        for (StrayWeighIn stray : days.strays()) {
            notes.add("The weigh-in of " + Fmt.weighIn(stray.weighIn().kg()) + " kg on "
                    + Fmt.dayOfMonth(stray.weighIn().date()) + " is left out: it's "
                    + Fmt.number(Math.abs(stray.off()), 1) + " kg " + (stray.off() > 0 ? "above" : "below")
                    + " the weigh-ins either side of it.");
        }
        fastChangeNote(b).ifPresent(notes::add);
        return notes;
    }

    /**
     * Said when weigh-ins moved faster than fat alone goes ({@code bmr.fastestChangePct} of body
     * weight a week), by more than their own swing could show: over these days, or over a look-back
     * just before them that the water is still settling from (§5.3). The kilos beyond that rate are
     * water, which the sum can't tell from fat: it reads as a resting burn that's too high (weight
     * falling) or too low (rising), so the method counts these days for less, and this says so.
     */
    private static Optional<String> fastChangeNote(BmrPoint b) {
        FastChange fast = b.fastChange();
        if (b.observed() == null || fast == null || fast.beyond() <= 0 || b.weighInSwing() == null) {
            return Optional.empty();
        }
        // These days' own change is the one to name when it's fast itself; otherwise the earlier one.
        double clear = 2 * Math.sqrt(2) * b.weighInSwing();
        FastChange own = new FastChange(b.periodFrom(), b.periodTo(), b.weightChange(), b.fastestChange());
        boolean ownIsFast = own.beyond() > 0 && Math.abs(own.change()) > clear;
        FastChange said = ownIsFast ? own : fast;
        double change = said.change();
        if (Math.abs(change) <= clear) {
            return Optional.empty();
        }
        if (b.previous() != null) {
            // Only when it's what stands between the days and the figure: falling weight reads high.
            boolean waterSide = (change < 0) == (b.observed() > b.previous());
            if (!waterSide || inLine(b)) {
                return Optional.empty();
            }
        }
        String days = said.days() == 1 ? "a day" : said.days() + " days";
        String reads = (change < 0 ? "higher" : "lower") + " resting burn, so these days count for less.";
        return Optional.of("Your weigh-ins " + (change < 0 ? "fell " : "rose ") + Fmt.number(Math.abs(change), 1)
                + " kg in "
                + (ownIsFast
                        ? days + ", faster than body fat changes. Part is water, which reads as a "
                        : "the " + days + " to " + Fmt.dayOfMonth(said.to())
                                + ", faster than body fat changes. Part was water, which still reads as a ")
                + reads);
    }

    /** Whether the fast change is the one these days' own weigh-ins show, not one from just before them. */
    private static boolean ownChange(BmrPoint b, FastChange fast) {
        return fast.from().equals(b.periodFrom()) && fast.to().equals(b.periodTo());
    }

    /**
     * Said when the smoothed weight (§5.2) disagrees with the weigh-ins used. Either it has sat to one
     * side of every one of them, by {@link #TREND_OFF_SWINGS} swings or more on average; or, read from
     * it, the weight change would put these days further off than both the figure's margin and their
     * own. The weigh-ins are measurements and the smoothed weight is a slow average of them and older
     * ones, so it's the one that's behind. Not said of a sum far from the figure: there it's the
     * weigh-ins or the log that need a look, and the line through them may be what's out.
     */
    private static Optional<String> smoothedNote(BmrPoint b, EngineParams p) {
        TrendCheck trend = b.trend();
        if (trend == null || b.observed() == null || b.held() || farOut(b)) {
            return Optional.empty();
        }
        if (trend.off()
                && trend.gap() != null
                && b.weighInSwing() != null
                && Math.abs(trend.gap()) >= TREND_OFF_SWINGS * b.weighInSwing()) {
            String now = trend.now() == null ? "" : ", now " + Fmt.number(trend.now(), 1) + " kg,";
            return Optional.of("Your smoothed weight" + now + " has been " + (trend.gap() > 0 ? "below" : "above")
                    + " every one of these weigh-ins, by " + Fmt.number(Math.abs(trend.gap()), 1)
                    + " kg on average. It's a slow average that hasn't caught up, so it isn't used here.");
        }
        if (trend.change() == null || b.weightChange() == null || b.periodDays() == null) {
            return Optional.empty();
        }
        // How far apart the two weight changes put these days, kcal a day.
        double apart = p.bmrKcalPerKg() * Math.abs(trend.change() - b.weightChange()) / b.periodDays();
        double margin = Math.max(b.observedSd(), b.estimateSd() == null ? 0 : b.estimateSd());
        if (apart <= margin) {
            return Optional.empty();
        }
        return Optional.of("Your smoothed weight " + moved(trend.change()) + " over these days, where your weigh-ins "
                + moved(b.weightChange())
                + ". It's a slow average still catching up with them, so it isn't used here.");
    }

    private static String moved(double kg) {
        String by = Fmt.number(Math.abs(kg), 1) + " kg";
        return Math.abs(kg) < 0.05 ? "held level" : (kg > 0 ? "rose " : "fell ") + by;
    }

    /**
     * What there is to say about the days between the weigh-ins, which the sheet puts with its picture
     * of them: why a day filled in later doesn't count, and what the days that don't count do to the
     * figure. How many there are of each is in the picture.
     */
    private static List<String> dayNotes(BmrPoint b, Days days) {
        if (b.periodDays() == null) {
            return List.of();
        }
        List<String> notes = new ArrayList<>();
        int filled = days.filledLater();
        if (filled > 0) {
            notes.add(
                    filled == 1
                            ? "The day filled in later isn't counted: it's an estimate, and may be worked out from this"
                                    + " figure."
                            : "Days filled in later aren't counted: they're estimates, and some are worked out from this"
                                    + " figure.");
        }
        if (b.observed() != null && b.daysUsed() < b.periodDays()) {
            notes.add("Days that aren't counted are taken to be like the ones that are, which widens the give or"
                    + " take.");
        }
        return notes;
    }

    /** Flagged, never corrected: the figure is outside the expected range around the starting figure. */
    private static Optional<String> outsideRange(BmrPoint b) {
        if (b.plausibility() != Plausibility.BELOW_BAND && b.plausibility() != Plausibility.ABOVE_BAND) {
            return Optional.empty();
        }
        boolean below = b.plausibility() == Plausibility.BELOW_BAND;
        return Optional.of(Fmt.kcal(b.estimate()) + " kcal is " + (below ? "below" : "above")
                + " the expected range of " + Fmt.kcal(b.bandLow()) + "–" + Fmt.kcal(b.bandHigh())
                + " kcal around your starting figure. It's flagged, not corrected.");
    }

    /** Why there's no starting figure, and the quickest way to one. */
    private static String noStartingFigureNote(Days days) {
        if (days.profileComplete() && !days.weighedBefore()) {
            return "There's no starting figure yet: it's worked out from your height, age, sex and weight, and there's"
                    + " no weigh-in to take your weight from.";
        }
        return "There's no starting figure: add your height, date of birth and sex to your profile, or set one in"
                + " Calculations.";
    }

    /** The flag the sheet shows beside the figure, or null with none. */
    private static String flag(BmrPoint b) {
        return switch (b.plausibility()) {
            case BELOW_BAND -> "Below the expected range";
            case ABOVE_BAND -> "Above the expected range";
            default -> null;
        };
    }

    /** What "give or take" means, with the figure's own, and what it can't allow for. */
    private static String marginNote(BmrPoint b) {
        if (b.estimate() == null || b.estimateSd() == null) {
            return null;
        }
        double margin = plusMinus(b.estimateSd());
        if (flag(b) != null) {
            return "Give or take " + Fmt.kcal(margin) + " is how tightly your weigh-ins and logged days pin the"
                    + " figure. It can't allow for food or activity logged wrong, the usual reason a figure is outside"
                    + " the expected range.";
        }
        return "Give or take " + Fmt.kcal(margin) + " means your resting burn is most likely between "
                + Fmt.kcal(toTen(b.estimate() - margin)) + " and " + Fmt.kcal(toTen(b.estimate() + margin))
                + ": about two times in three it's inside that. It allows for your weight's day-to-day swings and for"
                + " days that aren't logged, not for food or activity logged wrong.";
    }

    private static double toTen(double kcal) {
        return Math.round(kcal / 10) * 10.0;
    }

    /** The fastest body fat changes, as the working names it: a percentage of body weight a week. */
    private static String fastest(EngineParams p) {
        return BigDecimal.valueOf(p.bmrFastestChangePct()).stripTrailingZeros().toPlainString() + "%";
    }

    private static String actualsFormula(EngineParams p) {
        return String.join(
                "\n",
                ACTUALS_FORMULA_LINES.stream()
                        .map(line -> line.replace("{fastest}", fastest(p)))
                        .toList());
    }

    private static final List<String> ACTUALS_FORMULA_LINES = List.of(
            "eaten − (resting + active) = weight change",
            "weight change = energy in a kilo × kg changed ÷ days",
            "these days = eaten − active − weight change",
            "margin from the weigh-ins = energy in a kilo × √2 × a weigh-in's swing ÷ days",
            "margin from days not logged = a day's swing × √(1 ÷ days logged − 1 ÷ days)",
            "margin from a fast change = energy in a kilo × kg changed beyond {fastest} of your weight a week ÷ days",
            "margin = √(from the weigh-ins² + from days not logged² + from a fast change²)",
            "share = figure's margin² ÷ (figure's margin² + margin² × days)",
            "figure = figure before + share × (these days − figure before)",
            "give or take = figure's margin × √(1 − share), to the nearest 10");

    private static List<String> actualsWorked(BmrPoint b, EngineParams p, Terms terms) {
        List<String> worked = new ArrayList<>();
        if (b.observed() == null) {
            worked.add("these days: nothing (" + gapText(b.gap(), true) + ")");
            worked.add(
                    b.estimate() == null ? "figure: none yet" : "figure = " + Fmt.kcal(b.estimate()) + " (unchanged)");
            return worked;
        }
        String rho = Fmt.number((double) p.bmrKcalPerKg(), 0);
        String days = b.periodDays() == 1 ? "1 day" : b.periodDays() + " days";
        worked.add("weight change = " + rho + " × " + Fmt.signed(Explainer.r2(b.weightChange()), 2) + " kg ÷ " + days
                + " = " + Fmt.kcal(terms.change()) + " kcal a day");
        worked.add("these days = " + Fmt.kcal(terms.eaten()) + " − " + Fmt.kcal(terms.active()) + " − "
                + Fmt.signed(terms.change(), 0) + " = " + Fmt.kcal(terms.resting()));
        worked.add("margin from the weigh-ins = " + rho + " × √2 × " + Fmt.number(b.weighInSwing(), 3) + " kg ÷ " + days
                + " = " + Fmt.kcal(b.observedSdWeighIns()));
        List<Double> margins = new ArrayList<>(List.of(b.observedSdWeighIns()));
        if (b.observedSdDays() > 0) {
            double swing = EvidenceBmr.daySwing(b.previous(), b.observed(), p);
            worked.add("margin from days not logged = " + Fmt.kcal(swing) + " × √(1 ÷ "
                    + Fmt.number(b.weightSum(), b.weightSum() == Math.rint(b.weightSum()) ? 0 : 1) + " − 1 ÷ "
                    + b.periodDays() + ") = " + Fmt.kcal(b.observedSdDays()));
            margins.add(b.observedSdDays());
        }
        if (part(b.observedSdFast()) > 0) {
            FastChange fast = b.fastChange();
            // Where the kilos are from, when it's a change seen just before these days.
            String from = ownChange(b, fast)
                    ? ""
                    : " (the change from " + Fmt.dayOfMonth(fast.from()) + " to " + Fmt.dayOfMonth(fast.to()) + ")";
            worked.add("margin from a fast change = " + rho + " × (" + Fmt.number(Math.abs(fast.change()), 2) + " − "
                    + Fmt.number(fast.fastest(), 2) + ") kg ÷ " + days + " = " + Fmt.kcal(b.observedSdFast()) + from);
            margins.add(b.observedSdFast());
        }
        if (margins.size() == 1) {
            worked.add(
                    "margin = " + Fmt.kcal(b.observedSd()) + " (every day logged), shown as " + give(b.observedSd()));
        } else {
            worked.add("margin = √("
                    + String.join(
                            " + ",
                            margins.stream().map(sd -> Fmt.kcal(sd) + "²").toList())
                    + ") = " + Fmt.kcal(b.observedSd()) + ", shown as " + give(b.observedSd()));
        }
        Double before = previousSd(b);
        if (b.estimate() == null) {
            worked.add("figure: none yet (the margin is over " + Fmt.percent(EvidenceBmr.FIRST_SUM_SHARE)
                    + " of these days' " + Fmt.kcal(terms.resting()) + ", and there's no starting figure)");
            return worked;
        }
        Double uncut = uncutShare(b);
        if (b.previous() == null || before == null || uncut == null) {
            worked.add("figure = " + Fmt.kcal(b.estimate()) + " (these days, with no starting figure), give or take "
                    + give(b.estimateSd()));
            return worked;
        }
        worked.add("share = " + Fmt.kcal(before) + "² ÷ (" + Fmt.kcal(before) + "² + " + Fmt.kcal(b.observedSd())
                + "² × " + b.periodDays() + ") = " + share(uncut));
        if (farOut(b)) {
            double usual = Math.hypot(before, b.observedSdWeighIns());
            double reach = EvidenceBmr.FADE_SDS * usual;
            double away = Math.abs(terms.resting() - whole(r(b.previous())));
            worked.add("far from the figure: " + Fmt.kcal(away) + " away, over " + Fmt.number(EvidenceBmr.FADE_SDS, 0)
                    + " × √(" + Fmt.kcal(before) + "² + " + Fmt.kcal(b.observedSdWeighIns()) + "²) = "
                    + Fmt.kcal(reach) + ", so share × (" + Fmt.kcal(reach) + " ÷ " + Fmt.kcal(away) + ")² = "
                    + share(b.lambda()));
            if (b.held()) {
                worked.add("flagged: past " + Fmt.number(EvidenceBmr.HOLD_SDS, 0) + " × that distance, "
                        + Fmt.kcal(EvidenceBmr.HOLD_SDS * usual) + ", it's too far out to be right");
            }
        }
        worked.add("figure = " + Fmt.kcal(b.previous()) + " + " + Fmt.number(b.lambda(), 4) + " × ("
                + Fmt.kcal(terms.resting()) + " − " + Fmt.kcal(b.previous()) + ") = " + Fmt.kcal(b.estimate()));
        worked.add("give or take = " + Fmt.kcal(before) + " × √(1 − " + Fmt.number(b.lambda(), 4) + ") = "
                + Fmt.kcal(b.estimateSd()) + ", shown as " + give(b.estimateSd()));
        return worked;
    }

    /**
     * Every number the working uses, in the order it uses them. The formula is in words, so each is
     * named in words and none has a symbol.
     */
    private static List<Step> actualsSteps(BmrPoint b, EngineParams p, Terms terms) {
        Prior prior = b.prior();
        String shared = b.periodDays() == null || b.periodDays() < 2
                ? "Share: how far the figure moved towards these days"
                : "Share: how far the figure moved towards these days. " + b.periodDays() + " days share "
                        + (b.periodDays() - 1) + " with yesterday's, so they count as one part in " + b.periodDays();
        return List.of(
                step("Days it looks back", (double) b.windowDays(), "days"),
                step("Weigh-ins used", (double) b.weighIns(), null),
                step(
                        "Days, from the first weigh-in used to the last",
                        b.periodDays() == null ? null : b.periodDays().doubleValue(),
                        "days"),
                step("Days logged, of those: logged at the time", r(b.weightSum()), "days"),
                step("Eaten, a day", terms.eaten(), "kcal"),
                step("Active, a day", terms.active(), "kcal"),
                step("Kg changed, on the line through the weigh-ins", r(b.weightChange()), "kg"),
                step("Energy in a kilo", (double) p.bmrKcalPerKg(), "kcal/kg"),
                step("Weight change, a day", terms.change(), "kcal"),
                step("These days: the resting burn they add up to", terms.resting(), "kcal"),
                step(
                        "A weigh-in's swing: how far one usually sits from your weight",
                        b.weighInSwing() == null ? null : StatsApi.round(b.weighInSwing(), 3),
                        "kg"),
                step("Margin from the weigh-ins", r(b.observedSdWeighIns()), "kcal"),
                step(
                        "A day's swing: how far one day usually sits from your usual",
                        b.observed() == null ? null : r(EvidenceBmr.daySwing(b.previous(), b.observed(), p)),
                        "kcal"),
                step("Margin from days not logged", r(b.observedSdDays()), "kcal"),
                step(
                        "Fast change: kg your weigh-ins moved where they ran furthest ahead of body fat",
                        b.fastChange() == null
                                ? null
                                : Explainer.r2(b.fastChange().change()),
                        "kg"),
                step(
                        "The most body fat changes in that time: " + fastest(p) + " of your weight a week",
                        b.fastChange() == null
                                ? null
                                : Explainer.r2(b.fastChange().fastest()),
                        "kg"),
                step("Margin from a fast change", r(b.observedSdFast()), "kcal"),
                step("Margin: how far out these days may be", r(b.observedSd()), "kcal"),
                step(startLabel(prior), prior == null ? null : r(prior.kcal()), "kcal"),
                step("Figure before: yesterday's", r(b.previous()), "kcal"),
                step("Figure's margin, before today counted", r(previousSd(b)), "kcal"),
                step(shared, StatsApi.round(b.lambda(), 4), null),
                step("Figure: your resting burn", r(b.estimate()), "kcal"),
                step("Give or take, before it's rounded to the nearest 10", r(b.estimateSd()), "kcal"));
    }

    private static Step step(String label, Double value, String unit) {
        return new Step("", label, value, unit);
    }

    private static String startLabel(Prior prior) {
        if (prior == null) {
            return "Starting figure: none";
        }
        return prior.source() == Prior.Source.START_KCAL
                ? "Starting figure, set by hand"
                : "Starting figure, from your height, weight, age and sex";
    }

    // ---- The earlier method: the smoothed weight over a fixed window ----

    private static List<String> windowedWhy(BmrPoint b, EngineParams p, Terms terms, Days days, String when) {
        String moved = b.previous() == null || b.estimate() == null
                ? ""
                : ": " + when + " it went from " + Fmt.kcal(b.previous()) + " to " + Fmt.kcal(b.estimate());
        if (b.observed() == null) {
            String first = capitalised(gapText(b.gap(), false)) + ".";
            if (b.estimate() == null) {
                return List.of(first, standsLine(b, days));
            }
            return List.of(first, "So it moves towards your starting figure" + moved + ".");
        }
        String first = "Looking back " + b.windowDays() + " days, your logged days and smoothed weight put it at "
                + Fmt.kcal(terms.resting())
                + (b.held() ? ", outside the expected range, so it counts as " + Fmt.kcal(terms.used()) + "." : ".");
        String pace = "It moves " + Fmt.percent(p.bmrSmoothingBeta()) + " of the way there each day" + moved + ".";
        if (b.leaningOnPrior()) {
            return List.of(
                    first,
                    "Only " + Fmt.percent(b.coverage())
                            + " of those days are logged, so it's mixed with your starting figure. " + pace);
        }
        return List.of(first, pace);
    }

    private static String windowedNext(BmrPoint b) {
        if (b.plausibility() == Plausibility.BELOW_BAND || (b.held() && b.observed() < b.observedUsed())) {
            return "Check for days logged only in part, or activity counted twice.";
        }
        if (b.plausibility() == Plausibility.ABOVE_BAND || b.held()) {
            return "Check for food logged twice, or activity that wasn't logged.";
        }
        return switch (b.gap()) {
            case NO_WEIGH_INS, NO_TREND_SPAN, ONE_WEIGH_IN -> "Weigh in, and again in a few days.";
            case NO_COMPLETE_DAYS -> "Log what you eat on the days it looks back over.";
            case NONE ->
                b.leaningOnPrior()
                        ? "Log more of the days it looks back over, so it rests on your own data."
                        : "Nothing to do: it keeps itself up to date as you weigh in and log.";
        };
    }

    private static List<String> windowedNotes(BmrPoint b, EngineParams p, Terms terms) {
        List<String> notes = new ArrayList<>();
        if (b.leaningOnPrior() && b.prior() != null) {
            notes.add("Mixed with your starting figure: " + Fmt.percent(b.coverage()) + " of the last "
                    + b.windowDays() + " days are logged, under the " + Fmt.percent(p.bmrMinCoverage())
                    + " it takes for the sum to count in full, so " + Fmt.percent(1 - b.lambda())
                    + " comes from your starting figure of "
                    + Fmt.kcal(b.prior().kcal()) + " kcal.");
        }
        if (b.held()) {
            notes.add(windowedHeldNote(b, terms));
        } else {
            outsideRange(b).ifPresent(notes::add);
        }
        return notes;
    }

    /** Why the sum was held to the expected range, naming what drove it. */
    private static String windowedHeldNote(BmrPoint b, Terms terms) {
        boolean below = b.observed() < b.observedUsed();
        StringBuilder text = new StringBuilder("The sum comes to ")
                .append(Fmt.kcal(terms.resting()))
                .append(" kcal, ")
                .append(below ? "below" : "above")
                .append(" the expected range of ")
                .append(Fmt.kcal(b.bandLow()))
                .append("–")
                .append(Fmt.kcal(b.bandHigh()))
                .append(" kcal, so it counts as ")
                .append(Fmt.kcal(terms.used()))
                .append(". ");
        boolean weightDriven = b.impliedBalance() != null
                && Math.abs(b.impliedBalance()) >= FAST_CHANGE_KCAL
                && (b.impliedBalance() > 0) == below;
        if (weightDriven) {
            text.append("Your smoothed weight ")
                    .append(b.weightChange() > 0 ? "rose " : "fell ")
                    .append(Fmt.kg(Math.abs(Explainer.r2(b.weightChange()))))
                    .append(" kg in ")
                    .append(b.periodDays())
                    .append(" days, which is ")
                    .append(Fmt.kcal(Math.abs(terms.change())))
                    .append(
                            " kcal a day. A change that fast is more often water, a different scale or few weigh-ins than ")
                    .append(b.impliedBalance() > 0 ? "fat gained" : "fat lost")
                    .append(".");
        } else if (below) {
            text.append("Check for days logged only in part, or activity counted twice.");
        } else {
            text.append("Check for food logged twice, or activity that wasn't logged.");
        }
        return text.toString();
    }

    private static final String WINDOWED_FORMULA = String.join(
            "\n",
            "eaten − (resting + active) = weight change",
            "coverage = Σ w(day) ÷ N",
            "sum = Ī − Ā − ρ × ΔT ÷ days",
            "sum used = sum, held to the expected range",
            "λ = min(1, coverage ÷ minCoverage)",
            "B_raw = λ × sum used + (1 − λ) × starting figure",
            "B = B(yesterday) + β × (B_raw − B(yesterday))");

    private static List<String> windowedWorked(BmrPoint b, EngineParams p, Terms terms) {
        Prior prior = b.prior();
        List<String> worked = new ArrayList<>();
        worked.add("coverage = " + Fmt.number(b.weightSum(), 1) + " ÷ " + b.windowDays() + " = "
                + Fmt.percent(b.coverage()));
        if (b.observed() != null) {
            worked.add("sum = " + Fmt.kcal(terms.eaten()) + " − " + Fmt.kcal(terms.active()) + " − "
                    + Fmt.number((double) p.bmrKcalPerKg(), 0) + " × " + Fmt.signed(Explainer.r2(b.weightChange()), 2)
                    + " ÷ " + b.periodDays() + " = " + Fmt.kcal(terms.resting()));
            worked.add("sum used = " + Fmt.kcal(terms.used())
                    + (b.held() ? " (held to " + Fmt.kcal(b.bandLow()) + "–" + Fmt.kcal(b.bandHigh()) + ")" : ""));
        } else {
            worked.add("sum: none (" + gapText(b.gap(), false) + ")");
        }
        worked.add("λ = " + Fmt.number(b.lambda(), 2));
        if (prior != null && b.observed() != null) {
            worked.add("B_raw = " + Fmt.number(b.lambda(), 2) + " × " + Fmt.kcal(terms.used()) + " + "
                    + Fmt.number(1 - b.lambda(), 2) + " × " + Fmt.kcal(prior.kcal()) + " = " + Fmt.kcal(b.raw()));
        } else {
            worked.add("B_raw = " + Fmt.kcal(b.raw()));
        }
        if (b.previous() != null && b.raw() != null) {
            worked.add("B = " + Fmt.kcal(b.previous()) + " + " + Fmt.number(p.bmrSmoothingBeta(), 2) + " × ("
                    + Fmt.kcal(b.raw()) + " − " + Fmt.kcal(b.previous()) + ") = " + Fmt.kcal(b.estimate()));
        } else {
            worked.add("B = " + Fmt.kcal(b.estimate()));
        }
        return worked;
    }

    private static List<Step> windowedSteps(BmrPoint b, EngineParams p, Terms terms) {
        Prior prior = b.prior();
        return List.of(
                new Step("N", "Days it looks back", (double) b.windowDays(), "days"),
                new Step("Σw", "Days logged, weighted by how they were logged", r(b.weightSum()), "days"),
                new Step("coverage", "Share of those days logged", r(b.coverage()), null),
                new Step("Ī", "Eaten, a day", terms.eaten(), "kcal"),
                new Step("Ā", "Active burn, a day", terms.active(), "kcal"),
                new Step("ΔT", "Change in smoothed weight", r(b.weightChange()), "kg"),
                new Step(
                        "days",
                        "Days the change covers",
                        b.periodDays() == null ? null : b.periodDays().doubleValue(),
                        "days"),
                new Step("ρ", "Energy in a kilo", (double) p.bmrKcalPerKg(), "kcal/kg"),
                new Step("ρΔT÷days", "Weight change, a day", terms.change(), "kcal"),
                new Step("sum", "Resting burn these days add up to", terms.resting(), "kcal"),
                new Step("sum used", "The sum as it counts", terms.used(), "kcal"),
                new Step("prior", priorLabel(prior), prior == null ? null : r(prior.kcal()), "kcal"),
                new Step("λ", "Share given to the sum", r(b.lambda()), null),
                new Step("B_raw", "The sum mixed with the starting figure", r(b.raw()), "kcal"),
                new Step("β", "How far it moves each day", p.bmrSmoothingBeta(), null),
                new Step("B(yesterday)", "The figure the day before", r(b.previous()), "kcal"),
                new Step("B", "Resting burn", r(b.estimate()), "kcal"));
    }

    // ---- Shared ----

    /** Whether the profile has what a starting figure is worked out from, so only a weight can be missing. */
    private static boolean hasProfile(BodyProfile profile) {
        return profile != null && profile.dateOfBirth() != null && profile.sex() != null && profile.heightCm() != null;
    }

    /**
     * A resting burn figure's confidence as the stats service gives it (FR-COACH-13), from how tightly
     * the data pins it rather than from a count: a starting figure is a reading not yet checked, then
     * an early read, then firm.
     *
     * @param loggedDays the days logged in the days it looks back over
     */
    static FigureConfidence figureConfidence(BmrPoint b, int loggedDays) {
        String noun = FigureConfidence.noun("bmr.estimate");
        String around = "give or take " + Fmt.kcal(plusMinus(b.estimateSd())) + " kcal";
        return switch (b.confidence()) {
            case STARTING ->
                new FigureConfidence(
                        ConfidenceTier.FEW,
                        loggedDays,
                        noun,
                        "Starting figure: your weigh-ins and logged days haven't checked it yet");
            case EARLY ->
                new FigureConfidence(ConfidenceTier.EARLY, loggedDays, noun, "Early read, " + around + " so far");
            case FIRM ->
                new FigureConfidence(
                        ConfidenceTier.FIRM, loggedDays, noun, "Pinned by weigh-ins and logged days, " + around);
        };
    }

    /** A margin as the sheet gives it: to the nearest 10 kcal, and never less than 10. */
    static Double plusMinus(Double sd) {
        return sd == null ? null : Double.valueOf(Math.max(10, Math.round(sd / 10) * 10));
    }

    /** A share as a percentage, to a tenth, and finer when it's tiny. */
    private static String share(double share) {
        return Fmt.number(share * 100, share < 0.001 ? 3 : 1) + "%";
    }

    private static String give(Double sd) {
        return Fmt.kcal(plusMinus(sd));
    }

    /**
     * How far out the figure was before today's days counted: yesterday's margin, a day looser.
     * Worked back from today's, since counting them shrinks it by the share they took.
     */
    private static Double previousSd(BmrPoint b) {
        if (b.estimateSd() == null || b.previous() == null || b.lambda() >= 1) {
            return null;
        }
        return b.estimateSd() / Math.sqrt(1 - b.lambda());
    }

    /**
     * Whether what the days say is too loosely pinned to say much on its own: it may be out by more
     * than half the width of the expected range around the starting figure, so it says no more than
     * the range does.
     */
    private static boolean loose(BmrPoint b) {
        if (b.observedSd() == null) {
            return false;
        }
        if (b.bandLow() != null && b.bandHigh() != null) {
            return b.observedSd() > (b.bandHigh() - b.bandLow()) / 2;
        }
        double of = b.estimate() != null ? b.estimate() : b.observed();
        return b.observedSd() > Math.abs(of) * LOOSE_OF_FIGURE;
    }

    private static String priorLabel(Prior prior) {
        if (prior == null) {
            return "Starting figure (none)";
        }
        return prior.source() == Prior.Source.START_KCAL
                ? "Starting figure (bmr.startKcal)"
                : "Starting figure (Mifflin–St Jeor × bmr.priorFactor)";
    }

    private static String gapText(Gap gap, boolean actuals) {
        return switch (gap) {
            case NONE -> "";
            case NO_COMPLETE_DAYS ->
                actuals
                        ? "no food logged at the time between your weigh-ins"
                        : "no days logged in the days it looks back over";
            case NO_WEIGH_INS -> "no weigh-ins in the days it looks back over, so the weight change can't be seen";
            case NO_TREND_SPAN -> "weigh-ins only started today, so there's no change to measure yet";
            case ONE_WEIGH_IN -> "one weigh-in so far, and it takes two to see a change";
        };
    }

    private static String capitalised(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static Double r(Double value) {
        return StatsService.round(value);
    }
}
