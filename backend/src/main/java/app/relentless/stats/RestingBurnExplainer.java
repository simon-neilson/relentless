package app.relentless.stats;

import app.relentless.engine.BmrPoint;
import app.relentless.engine.BmrPoint.Gap;
import app.relentless.engine.BmrPoint.Plausibility;
import app.relentless.engine.BmrPoint.WeightSource;
import app.relentless.engine.DayResult;
import app.relentless.engine.EnergyModel;
import app.relentless.engine.EngineParams;
import app.relentless.engine.EvidenceBmr;
import app.relentless.engine.Prior;
import app.relentless.stats.ExplainApi.BmrHistoryDay;
import app.relentless.stats.ExplainApi.BmrLineSegment;
import app.relentless.stats.ExplainApi.BmrLookBack;
import app.relentless.stats.ExplainApi.BmrWorking;
import app.relentless.stats.ExplainApi.BreakdownPart;
import app.relentless.stats.ExplainApi.Explanation;
import app.relentless.stats.FigureConfidence.ConfidenceTier;
import app.relentless.stats.RestingBurnFacts.Days;
import app.relentless.stats.RestingBurnFacts.Sheet;
import app.relentless.stats.RestingBurnFacts.Terms;
import app.relentless.stats.RestingBurnFacts.Told;
import app.relentless.stats.RestingBurnNext.Suspect;
import app.relentless.stats.RestingBurnNotes.WeighInNotes;
import app.relentless.stats.RestingBurnWhy.Rests;
import app.relentless.stats.StatsApi.BmrConfidence;
import app.relentless.stats.StatsApi.Mix;
import app.relentless.stats.StatsApi.WindowView;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Show the working for resting burn (FR-TRD-06, SPEC §5.3). Everything on the sheet hangs off one
 * equation over the days the weight change is read across:
 *
 * <pre>
 * eaten − (resting + active) = weight change
 * </pre>
 *
 * Eaten, active and the weight change are recorded; resting is the number that makes it add up. The
 * sheet gives the figure with how much it can be leaned on, the reason in two short lines, one thing
 * to do next, and the pictures and the numbers behind them. Every sentence is written here, once, so
 * the phone, the web and the coach all say the same thing.
 *
 * <p>Two numbers are both a resting burn, and the sheet never lets one be taken for the other: the
 * day's figure is "your resting burn", the one the app goes by, and what one stretch of days comes to
 * is where those days "put it on their own". How far out either may be is its "give or take", and
 * nothing else.
 *
 * <p>Three more rules keep it from contradicting itself. Days are counted one way: a stretch is "the
 * 6 days between your weigh-ins on 24 and 30 June", and a day is named by its own date, so a count
 * and its dates always agree. A "starting figure" is only ever the number worked out from the
 * profile or set by hand, and where a person hasn't met the name it's said in full: "the usual figure
 * for your height, weight, age and sex". And a day either is logged or was "filled in later", the
 * app's own name for a day estimated afterwards, which can't count: the sheet says which, since a
 * person can act on one and not the other.
 *
 * <p>This class puts the sheet together. Its parts are written beside it: the reason in {@link
 * RestingBurnWhy}, the one thing to do in {@link RestingBurnNext}, the notes in {@link
 * RestingBurnNotes}, what the pictures say in {@link RestingBurnPictures}, the numbers line by line
 * in {@link RestingBurnLines}, and the earlier method's sheet in {@link RestingBurnWindowed}. They
 * all read the same {@link RestingBurnFacts}, judge a stretch of days by the same {@link
 * RestingBurnSum}, and name things with the same {@link RestingBurnWords}, which is what keeps one
 * part of the sheet from contradicting another.
 */
@Component
class RestingBurnExplainer {

    /** The numbers of days the working compares looking back, beside the user's own. */
    private static final List<Integer> LOOK_BACK = List.of(7, 14, 21, 28);

    /** Days of history the working draws. */
    private static final int HISTORY_DAYS = 28;

    private static final String TREND_METHOD = "trend.method";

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
            TREND_METHOD,
            "activity.activeKcalSource",
            "activity.kcalPerStepPerKg",
            "activity.kcalPerKmPerKg");

    private static final String WHAT_IT_IS = "Resting burn is the energy your body uses in a day before any activity.";

    /** The same under the figure, where its name is already above it. */
    private static final String ABOUT = "The energy your body uses in a day, before any activity.";

    private static final String NOT_MEASURED = "It isn't measured: it's the number that makes the rest add up.";

    private final SnapshotLoader loader;
    private final EnergyModel model;
    private final Clock clock;

    RestingBurnExplainer(SnapshotLoader loader, EnergyModel model, Clock clock) {
        this.loader = loader;
        this.model = model;
        this.clock = clock;
    }

    /**
     * The settings the sheet lists: those the method in use reads.
     *
     * @param readsTrend whether the figure read the weight trend at all. The usual method reads it
     *     only to take a weight for the starting figure when there's no weigh-in to take it from, and
     *     a sheet that says the trend isn't used doesn't then list how the trend is worked out
     */
    List<String> settings(String method, boolean readsTrend) {
        Set<String> unused = model.bmrSettingsUnusedBy(method);
        return SETTINGS.stream()
                .filter(key -> !unused.contains(key) && (readsTrend || !key.equals(TREND_METHOD)))
                .toList();
    }

    /** Whether a day's figure read the weight trend: for its weight change, or for its starting figure's weight. */
    private static boolean readsTrend(BmrPoint b) {
        Prior prior = b.prior();
        return b.weightSource() == WeightSource.TREND
                || (prior != null && prior.weight() != null && !prior.weight().fromWeighIns());
    }

    /**
     * @param withLookBack whether to rerun the day looking back other numbers of days; the settings
     *     preview doesn't show them
     */
    Explanation explain(
            UUID userId, Snapshot snapshot, LocalDate day, Map<String, String> descriptions, boolean withLookBack) {
        DayResult result = snapshot.timeline().on(day);
        EngineParams p = snapshot.params();
        if (result == null) {
            return nothingYet(snapshot, day, descriptions, settings(p.bmrMethod(), false));
        }
        BmrPoint b = result.bmr();
        List<String> settings = settings(p.bmrMethod(), readsTrend(b));
        boolean actuals = b.weightSource() == WeightSource.WEIGH_INS;
        Told told = new Told(day.equals(snapshot.today()));
        Days days = Days.of(snapshot, b, p, day);
        Terms terms = Terms.of(b, p);
        Sheet sheet = actuals
                ? actualsSheet(snapshot, b, p, terms, days, told)
                : RestingBurnWindowed.windowedSheet(b, p, terms, days, told);

        List<BreakdownPart> parts = new ArrayList<>();
        double share = Explainer.share(snapshot, result, day, clock);
        if (share < 1 && b.estimate() != null) {
            // Today's card shows the resting burn so far (FR-TRD-08): it builds up evenly through the day.
            // In whole kcal, so the two parts add up to the day as it's shown.
            double wholeDay = RestingBurnWords.whole(RestingBurnWords.r(b.estimate()));
            double soFar = RestingBurnWords.whole(RestingBurnWords.r(b.estimate() * share));
            parts.add(new BreakdownPart(
                    "Burned so far", Fmt.percent(share) + " of the day has gone", soFar, "kcal", 0, null));
            parts.add(new BreakdownPart("Still to come today", null, wholeDay - soFar, "kcal", 0, null));
            parts.add(new BreakdownPart("Whole day", "Your resting burn for a full day", wholeDay, "kcal", 0, null));
        }
        List<BmrLookBack> lookBack = withLookBack ? lookBack(userId, snapshot, day) : List.of();
        return new Explanation(
                "bmr.estimate",
                "Resting burn",
                day,
                RestingBurnWords.r(b.estimate()),
                "kcal",
                actuals ? RestingBurnWords.ACTUALS_FORMULA : RestingBurnWindowed.WINDOWED_FORMULA,
                String.join(
                        "\n",
                        actuals
                                ? RestingBurnLines.actualsWorked(b, p, terms, told)
                                : RestingBurnWindowed.windowedWorked(b, p, terms)),
                actuals
                        ? RestingBurnLines.actualsSteps(b, p, terms, days, told)
                        : RestingBurnWindowed.windowedSteps(b, p, terms),
                new WindowView("last:" + b.windowDays() + "@" + day, b.windowFrom(), day, b.windowDays()),
                StatsApi.round(b.coverage(), 3),
                Mix.of(b.mix()),
                b.daysUsed(),
                days.inputs(),
                Explainer.settings(p, descriptions, settings),
                WHAT_IT_IS + " " + NOT_MEASURED + " " + String.join(" ", sheet.why()),
                sheet.everyNote(),
                EngineSettings.hash(p),
                parts,
                working(snapshot, b, p, terms, day, days, told, sheet, lookBack));
    }

    /**
     * The sheet for someone with nothing logged at all: the same shape as for anyone else with no
     * figure, so the first thing a new person sees says what resting burn is and how to get one.
     */
    private Explanation nothingYet(
            Snapshot snapshot, LocalDate day, Map<String, String> descriptions, List<String> settings) {
        EngineParams p = snapshot.params();
        boolean profile = RestingBurnFacts.hasProfile(snapshot.profile());
        List<String> why = List.of(
                RestingBurnWhy.NOT_WEIGHED_IN, profile ? RestingBurnWhy.NEEDS_WEIGHT : RestingBurnWhy.NEEDS_PROFILE);
        String next = RestingBurnNext.firstStepsNext(profile);
        // The next step says what's missing, so there's nothing to add under it.
        List<String> notes = List.of();
        BmrWorking working = new BmrWorking(
                p.bmrMethod(),
                ABOUT,
                null,
                null,
                null,
                null,
                null,
                why,
                next,
                notes,
                List.of(),
                null,
                RestingBurnPictures.nothingKnown(),
                null,
                List.of(),
                null,
                null,
                null,
                null,
                null,
                null,
                0,
                List.of(),
                null,
                p.bmrMethod().equals(EvidenceBmr.NAME),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                null,
                null,
                null,
                null,
                p.bmrKcalPerKg(),
                false,
                "no weigh-ins yet, so the weight change can't be seen",
                null,
                false,
                null,
                null,
                false,
                List.of(),
                List.of());
        return new Explanation(
                "bmr.estimate",
                "Resting burn",
                day,
                null,
                "kcal",
                "",
                "",
                List.of(),
                new WindowView("range:" + day + ".." + day, day, day, 1),
                0,
                Mix.of(app.relentless.engine.ProvenanceMix.NONE),
                0,
                List.of(),
                Explainer.settings(p, descriptions, settings),
                WHAT_IT_IS + " " + NOT_MEASURED + " " + String.join(" ", why),
                notes,
                EngineSettings.hash(p),
                List.of(),
                working);
    }

    private static BmrWorking working(
            Snapshot snapshot,
            BmrPoint b,
            EngineParams p,
            Terms terms,
            LocalDate day,
            Days days,
            Told told,
            Sheet sheet,
            List<BmrLookBack> lookBack) {
        List<BmrHistoryDay> history = new ArrayList<>();
        BmrPoint firstDrawn = null;
        for (LocalDate d = day.minusDays(HISTORY_DAYS - 1L); !d.isAfter(day); d = d.plusDays(1)) {
            DayResult result = snapshot.timeline().on(d);
            if (result == null || result.bmr() == null || result.bmr().estimate() == null) {
                continue;
            }
            BmrPoint point = result.bmr();
            firstDrawn = firstDrawn == null ? point : firstDrawn;
            // A flagged figure has no give or take, on the day it's shown or in the weeks behind it.
            history.add(new BmrHistoryDay(
                    d,
                    RestingBurnWords.r(point.estimate()),
                    RestingBurnWords.flag(point) == null ? RestingBurnWords.plusMinus(point.estimateSd()) : null,
                    point.held()));
        }
        boolean actuals = b.weightSource() == WeightSource.WEIGH_INS;
        Prior prior = b.prior();
        boolean flagged = RestingBurnWords.flag(b) != null;
        boolean drawn = history.size() >= 2 && !flagged;
        return new BmrWorking(
                p.bmrMethod(),
                ABOUT,
                flagged ? null : BmrConfidence.of(b),
                label(b),
                !flagged && BmrConfidence.of(b) != null && stale(b) ? b.checked() : null,
                flagged ? null : RestingBurnWords.plusMinus(b.estimateSd()),
                RestingBurnWords.flag(b),
                sheet.why(),
                sheet.next(),
                sheet.upFront(),
                sheet.dayNotes(),
                RestingBurnPictures.giveOrTakeNote(b, terms),
                actuals
                        ? RestingBurnPictures.equation(snapshot, b, p, terms, days)
                        : RestingBurnWindowed.windowedEquation(b, p, terms),
                RestingBurnPictures.weighInsNote(b, actuals),
                RestingBurnPictures.scale(b, terms, told, actuals),
                RestingBurnPictures.movedNote(b, p, terms, told, actuals),
                // A figure that's flagged isn't the person's resting burn, so its last four weeks
                // aren't a picture of anything they'd want to read.
                drawn
                        ? "Your resting burn, "
                                + Fmt.range(
                                        history.getFirst().date(),
                                        history.getLast().date())
                        : null,
                drawn && actuals ? RestingBurnPictures.historyNote(b, firstDrawn, terms) : null,
                b.periodFrom(),
                b.periodTo(),
                b.periodDays(),
                b.daysUsed(),
                days.squares(),
                days.squaresTitle(b.observed() != null, sheet.dayNotes()),
                actuals,
                days.weighIns(),
                days.leftOut(),
                days.offTheLine(),
                b.segments().stream()
                        .map(s -> new BmrLineSegment(
                                s.from(), s.to(), StatsApi.round(s.start(), 2), StatsApi.round(s.end(), 2)))
                        .toList(),
                sheet.toCheck(),
                Explainer.r2(b.weightStart()),
                Explainer.r2(b.weightEnd()),
                Explainer.r2(b.weightChange()),
                p.bmrKcalPerKg(),
                b.held(),
                b.gap() == Gap.NONE ? null : RestingBurnWords.gapText(b.gap(), actuals),
                prior == null ? null : RestingBurnWords.r(prior.kcal()),
                prior != null && prior.source() == Prior.Source.MIFFLIN_ST_JEOR,
                RestingBurnWords.r(b.bandLow()),
                RestingBurnWords.r(b.bandHigh()),
                actuals && RestingBurnNotes.trendSaid(b, p).isPresent(),
                history,
                lookBack);
    }

    /**
     * The words beside the bars. A flagged figure has its flag instead; a figure nothing in the days
     * it looks back over could check says when it last was, whatever it was then.
     */
    private static String label(BmrPoint b) {
        String flag = RestingBurnWords.flag(b);
        if (flag != null) {
            return flag;
        }
        BmrConfidence shown = BmrConfidence.of(b);
        if (shown == null) {
            return null;
        }
        return stale(b) ? "Last checked " + Fmt.dayLong(b.checked()) : shown.label();
    }

    /** Whether the figure is the person's own and no sum in the days it looks back over has counted. */
    private static boolean stale(BmrPoint b) {
        return b.established() && b.checked() != null && b.checked().isBefore(b.windowFrom());
    }

    /**
     * The few words that qualify resting burn wherever it's shown small, on Today and under the Trends
     * chart: the label on its working sheet, so the two never say different things. Null where
     * there's nothing to qualify: a firm figure that's been checked lately, or no figure. A method
     * with no such labels says only when it's leaning on the starting figure.
     */
    static String note(BmrPoint b) {
        if (b == null || b.estimate() == null) {
            return null;
        }
        if (BmrConfidence.of(b) == null && RestingBurnWords.flag(b) == null) {
            if (b.lowConfidence()) {
                return "Held to the range expected";
            }
            return b.leaningOnPrior() ? "Leaning on your starting figure" : null;
        }
        String label = label(b);
        return BmrConfidence.FIRM.label().equals(label) ? null : label;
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
            out.add(new BmrLookBack(
                    n,
                    n == yours,
                    point == null ? null : Terms.of(point, run.params()).resting(),
                    point == null ? null : RestingBurnWords.plusMinus(point.observedSd()),
                    point == null ? null : RestingBurnWords.r(point.estimate()),
                    point == null || RestingBurnWords.flag(point) != null
                            ? null
                            : RestingBurnWords.plusMinus(point.estimateSd()),
                    point == null ? null : label(point)));
        }
        return out;
    }

    private static Sheet actualsSheet(
            Snapshot snapshot, BmrPoint b, EngineParams p, Terms terms, Days days, Told told) {
        Rests rests = Rests.of(snapshot, b);
        List<String> why = RestingBurnWhy.actualsWhy(b, terms, days, told, rests);
        Optional<Suspect> suspect = b.observed() != null && b.segments().size() == 1
                ? Suspect.among(days.weighIns(), b.weighInSwing(), b.held() || RestingBurnSum.far(b))
                : Optional.empty();
        WeighInNotes about = WeighInNotes.of(b, p, days);
        List<String> notes = new ArrayList<>(RestingBurnWhy.flaggedNotes(b, terms, days));
        notes.addAll(about.first());
        RestingBurnNotes.fastChangeNote(b).ifPresent(notes::add);
        RestingBurnNotes.trendSaid(b, p).ifPresent(notes::add);
        notes.addAll(about.last());
        String next = RestingBurnNext.actualsNext(snapshot, b, p, days, suspect, about, told);
        // Said only when it's news: the why and the next step say it for someone with no figure at all.
        if (b.prior() == null && b.estimate() != null) {
            notes.add(RestingBurnNotes.noStartingFigureNote(true));
        }
        return new Sheet(
                why,
                next,
                notes,
                RestingBurnNotes.dayNotes(snapshot, b, p, days),
                suspect.map(Suspect::weighIn).orElse(null));
    }

    /**
     * A resting burn figure's confidence as the stats service gives it (FR-COACH-13), from how tightly
     * the data pins it rather than from a count, in the words the sheet uses: a rough estimate is a
     * reading not yet checked, then an early read, then firm. A flagged figure isn't one to lean on,
     * whatever pins it.
     *
     * @param loggedDays the days logged in the days it looks back over
     */
    static FigureConfidence figureConfidence(BmrPoint b, int loggedDays) {
        String noun = FigureConfidence.noun("bmr.estimate");
        String flag = RestingBurnWords.flag(b);
        if (flag != null) {
            boolean below = b.plausibility() == Plausibility.BELOW_BAND;
            return new FigureConfidence(
                    ConfidenceTier.FEW,
                    loggedDays,
                    noun,
                    flag + ": outside the range expected, most often from "
                            + (below ? "food that isn't logged" : "activity that isn't recorded"));
        }
        String around = "give or take " + Fmt.kcal(RestingBurnWords.plusMinus(b.estimateSd())) + " kcal";
        String checked = stale(b) ? ", last checked " + Fmt.dayLong(b.checked()) : "";
        return switch (BmrConfidence.of(b)) {
            case STARTING ->
                new FigureConfidence(
                        ConfidenceTier.FEW,
                        loggedDays,
                        noun,
                        BmrConfidence.STARTING.label() + ": your weigh-ins and logged days haven't checked it yet");
            case EARLY ->
                new FigureConfidence(ConfidenceTier.EARLY, loggedDays, noun, "Early read, " + around + checked);
            case FIRM -> new FigureConfidence(ConfidenceTier.FIRM, loggedDays, noun, "Firm, " + around + checked);
        };
    }
}
