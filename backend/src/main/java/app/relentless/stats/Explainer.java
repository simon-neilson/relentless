package app.relentless.stats;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.engine.BmrPoint;
import app.relentless.engine.DayInput;
import app.relentless.engine.DayResult;
import app.relentless.engine.EngineParams;
import app.relentless.engine.Prior;
import app.relentless.engine.Provenance;
import app.relentless.engine.ProvenanceMix;
import app.relentless.engine.Reading;
import app.relentless.stats.ExplainApi.BreakdownPart;
import app.relentless.stats.ExplainApi.Explanation;
import app.relentless.stats.ExplainApi.InputDay;
import app.relentless.stats.ExplainApi.SettingUsed;
import app.relentless.stats.ExplainApi.Step;
import app.relentless.stats.StatsApi.Mix;
import app.relentless.stats.StatsApi.WindowView;
import app.relentless.stats.source.DailyValue;
import app.relentless.stats.source.DayItems;
import app.relentless.stats.source.DayRecord;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Show the working (FR-TRD-06): for any calculated figure, the formula with the actual numbers, the
 * window and how much data was behind it, the days and sources that went in, the settings applied
 * and a plain-English explanation. For Estimated BMR it also says when the estimate is leaning on the
 * starting estimate because data was sparse.
 */
@Service
public class Explainer {

    /** The figures with their own working; any other metric is explained as an aggregate. */
    public static final List<String> FIGURES = List.of(
            "bmr.estimate",
            "energy.balance",
            "energy.balanceSmoothed",
            "energy.active",
            "energy.intake",
            "weight.trend",
            "aggregate");

    private static final List<String> BMR_SETTINGS = List.of(
            "bmr.method",
            "bmr.windowDays",
            "bmr.kcalPerKg",
            "bmr.minCoverage",
            "bmr.weightEstimated",
            "bmr.weightReconstructed",
            "bmr.smoothingBeta",
            "bmr.startKcal",
            "bmr.priorFactor",
            "bmr.bandLow",
            "bmr.bandHigh",
            "trend.method",
            "activity.activeKcalSource",
            "activity.kcalPerStepPerKg",
            "activity.kcalPerKmPerKg");

    private final RowLevelSecurity rowLevelSecurity;
    private final SnapshotLoader loader;
    private final EngineSettings engineSettings;
    private final StatsService stats;
    private final Metrics metrics;
    private final Clock clock;

    Explainer(
            RowLevelSecurity rowLevelSecurity,
            SnapshotLoader loader,
            EngineSettings engineSettings,
            StatsService stats,
            Metrics metrics,
            Clock clock) {
        this.rowLevelSecurity = rowLevelSecurity;
        this.loader = loader;
        this.engineSettings = engineSettings;
        this.stats = stats;
        this.metrics = metrics;
        this.clock = clock;
    }

    /**
     * @param figure one of {@link #FIGURES}, or a trend metric such as {@code measurement.waist.trend}
     * @param date the day of the figure; today when null
     * @param metric for {@code aggregate}: the metric
     * @param window for {@code aggregate}: the window
     * @param aggregation for {@code aggregate}: how it was aggregated
     */
    @Transactional(readOnly = true)
    public Explanation explain(
            UUID userId, String figure, LocalDate date, String metric, String window, String aggregation) {
        rowLevelSecurity.bindUser(userId);
        Snapshot snapshot = loader.load(userId);
        Map<String, String> descriptions = engineSettings.descriptions(userId);
        LocalDate day = date == null ? snapshot.today() : date;
        if (figure.equals("aggregate")) {
            if (metric == null || window == null || aggregation == null) {
                throw new InvalidWindowException("aggregate needs metric, window and aggregation");
            }
            return aggregate(snapshot, metric, Window.parse(window), Aggregation.parse(aggregation));
        }
        return switch (figure) {
            case "bmr.estimate", "bmr.raw" -> bmr(snapshot, day, descriptions);
            case "energy.balance" -> balance(snapshot, day, descriptions);
            case "energy.balanceSmoothed" -> smoothed(snapshot, day, descriptions);
            case "energy.active" -> active(snapshot, day, descriptions);
            case "energy.intake" -> intake(snapshot, day);
            default -> {
                Optional<EstimateCatalog.Equation> equation = Metrics.estimate(figure);
                if (equation.isPresent()) {
                    yield estimate(snapshot, equation.get(), day);
                }
                if (Metrics.isTrend(figure)) {
                    yield trend(snapshot, figure, day, descriptions);
                }
                throw new InvalidWindowException("Can't explain " + figure + "; use one of " + FIGURES);
            }
        };
    }

    private Explanation bmr(Snapshot snapshot, LocalDate day, Map<String, String> descriptions) {
        DayResult result = snapshot.timeline().on(day);
        EngineParams p = snapshot.params();
        if (result == null) {
            return empty(
                    snapshot,
                    "bmr.estimate",
                    "Resting burn",
                    day,
                    "kcal",
                    descriptions,
                    BMR_SETTINGS,
                    "There's no data yet, so there's no resting burn yet. It starts from your first logged day or weigh-in.");
        }
        BmrPoint b = result.bmr();
        Prior prior = b.prior();
        String formula = String.join(
                "\n",
                "coverage = Σ w(day) ÷ N",
                "B_obs = Ī − Ā − ρ × ΔT ÷ days",
                "λ = min(1, coverage ÷ minCoverage)",
                "B_raw = λ × B_obs + (1 − λ) × prior",
                "B = B(yesterday) + β × (B_raw − B(yesterday))");
        List<String> worked = new ArrayList<>();
        worked.add("coverage = " + Fmt.number(b.weightSum(), 1) + " ÷ " + b.windowDays() + " = "
                + Fmt.percent(b.coverage()));
        if (b.observed() != null) {
            worked.add("B_obs = " + Fmt.kcal(b.meanIntake()) + " − " + Fmt.kcal(b.meanActive()) + " − "
                    + Fmt.number((double) p.bmrKcalPerKg(), 0) + " × " + Fmt.signed(b.trendChange(), 2) + " ÷ "
                    + b.trendSpanDays() + " = " + Fmt.kcal(b.observed()));
        } else {
            worked.add("B_obs: none (" + gapText(b.gap()) + ")");
        }
        worked.add("λ = " + Fmt.number(b.lambda(), 2));
        if (prior != null && b.observed() != null) {
            worked.add("B_raw = " + Fmt.number(b.lambda(), 2) + " × " + Fmt.kcal(b.observed()) + " + "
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

        List<Step> steps = List.of(
                new Step("N", "Window", (double) b.windowDays(), "days"),
                new Step("Σw", "Days counted, weighted by provenance", r(b.weightSum()), "days"),
                new Step("coverage", "Coverage", r(b.coverage()), null),
                new Step("Ī", "Average intake", r(b.meanIntake()), "kcal"),
                new Step("Ā", "Average activity", r(b.meanActive()), "kcal"),
                new Step("ΔT", "Change in trend weight", r(b.trendChange()), "kg"),
                new Step(
                        "days",
                        "Days the change covers",
                        b.trendSpanDays() == null ? null : b.trendSpanDays().doubleValue(),
                        "days"),
                new Step("ρ", "Energy per kg", (double) p.bmrKcalPerKg(), "kcal/kg"),
                new Step("ρΔT÷days", "Implied daily balance", r(b.impliedBalance()), "kcal"),
                new Step("B_obs", "Observed", r(b.observed()), "kcal"),
                new Step("prior", priorLabel(prior), prior == null ? null : r(prior.kcal()), "kcal"),
                new Step("λ", "Share given to the observed value", r(b.lambda()), null),
                new Step("B_raw", "Today's raw estimate", r(b.raw()), "kcal"),
                new Step("β", "Smoothing", p.bmrSmoothingBeta(), null),
                new Step("B(yesterday)", "Yesterday's estimate", r(b.previous()), "kcal"),
                new Step("B", "Resting burn", r(b.estimate()), "kcal"));

        List<InputDay> inputs = new ArrayList<>();
        for (LocalDate d = b.windowFrom(); !d.isAfter(day); d = d.plusDays(1)) {
            DayInput input = snapshot.inputs().get(d);
            DayResult dayResult = snapshot.timeline().on(d);
            double w = input == null ? 0 : input.weight(p);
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
                    input == null ? "nothing logged" : source(input.dayMix())));
        }

        List<String> notes = new ArrayList<>();
        if (b.leaningOnPrior()) {
            notes.add("Leaning on your starting estimate: only " + Fmt.percent(b.coverage())
                    + " of the window has logged days, under the " + Fmt.percent(p.bmrMinCoverage())
                    + " needed to trust the observed value fully, so " + Fmt.percent(1 - b.lambda())
                    + " of today's raw estimate is your starting estimate of " + Fmt.kcal(prior.kcal()) + " kcal.");
        }
        if (b.lowConfidence()) {
            notes.add(
                    "Low confidence: " + Fmt.kcal(b.estimate()) + " kcal is "
                            + (b.plausibility() == BmrPoint.Plausibility.BELOW_BAND ? "below" : "above")
                            + " the plausible range of " + Fmt.kcal(b.bandLow()) + "–" + Fmt.kcal(b.bandHigh())
                            + " kcal around your starting estimate. It's flagged, not corrected: check for days logged only in part, or activity counted twice.");
        }
        if (b.gap() != BmrPoint.Gap.NONE) {
            notes.add("Nothing observed: " + gapText(b.gap()) + ".");
        }
        if (prior == null) {
            notes.add(
                    "There's no starting estimate: set bmr.startKcal, or add your date of birth, sex and height to your profile.");
        }

        String summary = bmrSummary(b, prior, p, day);
        List<ExplainApi.BreakdownPart> parts = new ArrayList<>();
        double share = share(snapshot, result, day);
        if (share < 1 && b.estimate() != null) {
            // Today's card shows the resting burn so far (FR-TRD-08): it builds up evenly through the day.
            parts.add(new ExplainApi.BreakdownPart(
                    "Burnt so far",
                    Fmt.percent(share) + " of the day has gone",
                    r(b.estimate() * share),
                    "kcal",
                    0,
                    null));
            parts.add(new ExplainApi.BreakdownPart(
                    "Still to come today", null, r(b.estimate() * (1 - share)), "kcal", 0, null));
            parts.add(new ExplainApi.BreakdownPart(
                    "Whole day", "Your resting burn for a full day", r(b.estimate()), "kcal", 0, null));
        }
        return new Explanation(
                "bmr.estimate",
                "Resting burn",
                day,
                r(b.estimate()),
                "kcal",
                formula,
                String.join("\n", worked),
                steps,
                new WindowView("last:" + b.windowDays() + "@" + day, b.windowFrom(), day, b.windowDays()),
                StatsApi.round(b.coverage(), 3),
                Mix.of(b.mix()),
                b.daysUsed(),
                inputs,
                settings(p, descriptions, BMR_SETTINGS),
                summary,
                notes,
                EngineSettings.hash(p),
                parts);
    }

    /**
     * How much of the resting burn has been burnt on the day, as Today shows it: the share of the day
     * gone while it's still open, otherwise all of it (FR-TRD-08).
     */
    private double share(Snapshot snapshot, DayResult result, LocalDate day) {
        if (result == null || !result.partial()) {
            return 1;
        }
        return EnergyParts.dayShare(day, snapshot.zone(), clock.instant());
    }

    private static String bmrSummary(BmrPoint b, Prior prior, EngineParams p, LocalDate day) {
        StringBuilder text = new StringBuilder();
        text.append(
                "Resting burn (your estimated BMR) is the energy you use in a day apart from logged activity. It's worked out from the gap between what you logged and what your weight change says your balance really was. ");
        text.append("On ")
                .append(Fmt.date(day))
                .append(" it's ")
                .append(Fmt.kcal(b.estimate()))
                .append(" kcal. ");
        if (b.observed() != null) {
            text.append("Over the ")
                    .append(b.windowDays())
                    .append(" days to ")
                    .append(Fmt.date(day))
                    .append(", ")
                    .append(b.daysUsed())
                    .append(" logged days counted, averaging ")
                    .append(Fmt.kcal(b.meanIntake()))
                    .append(" kcal in and ")
                    .append(Fmt.kcal(b.meanActive()))
                    .append(" kcal of activity. ");
            text.append("Your trend weight ")
                    .append(b.trendChange() <= 0 ? "fell " : "rose ")
                    .append(Fmt.kg(Math.abs(b.trendChange())))
                    .append(" kg, which means a daily ")
                    .append(b.impliedBalance() <= 0 ? "deficit" : "surplus")
                    .append(" of about ")
                    .append(Fmt.kcal(Math.abs(b.impliedBalance())))
                    .append(" kcal, so the observed value is ")
                    .append(Fmt.kcal(b.observed()))
                    .append(" kcal. ");
        }
        if (b.leaningOnPrior()) {
            text.append(
                            "There wasn't enough logged to trust that fully, so it's blended with your starting estimate of ")
                    .append(Fmt.kcal(prior.kcal()))
                    .append(" kcal. ");
        }
        text.append("Each day the estimate moves ")
                .append(Fmt.percent(p.bmrSmoothingBeta()))
                .append(" of the way towards the new value, so it changes gradually.");
        return text.toString();
    }

    private Explanation balance(Snapshot snapshot, LocalDate day, Map<String, String> descriptions) {
        DayResult result = snapshot.timeline().on(day);
        EngineParams p = snapshot.params();
        List<String> keys = List.of(
                "activity.activeKcalSource", "activity.kcalPerKmPerKg", "activity.kcalPerStepPerKg", "bmr.method");
        if (result == null || result.balance() == null) {
            return empty(
                    snapshot,
                    "energy.balance",
                    "Energy balance",
                    day,
                    "kcal",
                    descriptions,
                    keys,
                    "There's no balance for " + Fmt.date(day) + ": it needs logged food and a resting burn.");
        }
        DayInput input = snapshot.inputs().get(day);
        Double active = result.activeKcal() != null ? result.activeKcal() : Double.valueOf(0);
        // On a day still open, Today counts only the resting burn burnt so far (FR-TRD-08), so the
        // working matches the ring.
        double share = share(snapshot, result, day);
        Double bmr = result.bmr().estimate();
        Double restingSoFar = null;
        Double out = result.out();
        if (bmr != null) {
            double resting = share < 1 ? bmr * share : bmr;
            restingSoFar = resting;
            out = resting + active;
        }
        Double balance = result.intakeKcal() == null || out == null ? result.balance() : result.intakeKcal() - out;
        boolean soFar = share < 1;
        String restingLabel = soFar ? "Resting burn so far" : "Resting burn";
        String balanceWord = balance <= 0 ? "Deficit" : "Surplus";
        String worked = Fmt.kcal(result.intakeKcal()) + " − (" + Fmt.kcal(restingSoFar) + " + " + Fmt.kcal(active)
                + ") = " + Fmt.kcal(balance);
        List<String> notes = new ArrayList<>();
        if (result.partial()) {
            notes.add(
                    soFar
                            ? "The day is still open, so this is the balance so far: " + Fmt.percent(share)
                                    + " of the day's resting burn of " + Fmt.kcal(bmr) + " kcal has been burnt."
                            : "The day is still open, so this is the balance so far.");
        }
        activeNote(input, p).ifPresent(notes::add);
        String summary = "Energy balance is what you ate minus what you used: your resting burn plus active calories. "
                + (soFar ? "So far on " : "On ")
                + Fmt.date(day) + " you ate " + Fmt.kcal(result.intakeKcal()) + " kcal and used "
                + Fmt.kcal(out) + ", a " + (balance <= 0 ? "deficit" : "surplus") + " of "
                + Fmt.kcal(Math.abs(balance)) + " kcal.";
        // The day's burn in its four categories (Simon, 1 Dec 2026): resting burn (BMR), and the active
        // burn's steps, workouts and other activities.
        List<ExplainApi.BreakdownPart> parts = new ArrayList<>();
        parts.add(new ExplainApi.BreakdownPart("Eaten", null, r(result.intakeKcal()), "kcal", 0, null));
        parts.add(new ExplainApi.BreakdownPart(
                "− " + restingLabel,
                (soFar ? Fmt.percent(share) + " of " + Fmt.kcal(bmr) + " kcal for the whole day" : "Your BMR")
                        + ", burnt whatever you do",
                r(restingSoFar),
                "kcal",
                0,
                null));
        parts.add(new ExplainApi.BreakdownPart("− Active burn", null, r(active), "kcal", 0, null));
        EnergyParts.Categories c = EnergyParts.categories(input, snapshot.loggedWorkoutsKcal(day), p);
        if (c != null) {
            parts.add(new ExplainApi.BreakdownPart("Steps", null, r(c.steps()), "kcal", 1, null));
            parts.add(new ExplainApi.BreakdownPart("Workouts", null, r(c.workouts()), "kcal", 1, null));
            parts.add(new ExplainApi.BreakdownPart("Other activities", null, r(c.other()), "kcal", 1, null));
        }
        parts.add(new ExplainApi.BreakdownPart(
                "= " + balanceWord + (soFar ? " so far" : ""), null, r(Math.abs(balance)), "kcal", 0, null));
        return new Explanation(
                "energy.balance",
                "Energy balance",
                day,
                r(balance),
                "kcal",
                "balance = intake − (B + active)",
                worked,
                List.of(
                        new Step("intake", "Eaten", r(result.intakeKcal()), "kcal"),
                        new Step("B", restingLabel, r(restingSoFar), "kcal"),
                        new Step(
                                "active", "Active burn (" + p.activeKcalSource().setting() + ")", r(active), "kcal"),
                        new Step("balance", "Balance", r(balance), "kcal")),
                new WindowView("range:" + day + ".." + day, day, day, 1),
                input == null ? 0 : StatsApi.round(input.weight(p), 3),
                Mix.of(input == null ? ProvenanceMix.NONE : input.dayMix()),
                1,
                List.of(new InputDay(
                        day,
                        result.status(),
                        r(balance),
                        r(result.intakeKcal()),
                        r(result.activeKcal()),
                        result.weighIn(),
                        r(result.trendWeight()),
                        input == null ? 0 : r(input.weight(p)),
                        true,
                        input == null ? "nothing logged" : source(input.dayMix()))),
                settings(p, descriptions, keys),
                summary,
                notes,
                EngineSettings.hash(p),
                parts);
    }

    /**
     * Active burn, source by source (FR-TRD-08): the steps, the workouts and other logged activity,
     * and the watch, with which counted under {@code activity.activeKcalSource}.
     */
    private Explanation active(Snapshot snapshot, LocalDate day, Map<String, String> descriptions) {
        EngineParams p = snapshot.params();
        List<String> keys =
                List.of("activity.activeKcalSource", "activity.kcalPerKmPerKg", "activity.kcalPerStepPerKg");
        DayInput input = snapshot.inputs().get(day);
        if (input == null) {
            return empty(
                    snapshot,
                    "energy.active",
                    "Active burn",
                    day,
                    "kcal",
                    descriptions,
                    keys,
                    "Nothing active recorded on " + Fmt.date(day) + ": no steps, watch data or logged activity.");
        }
        EnergyParts.Active breakdown = EnergyParts.active(
                input,
                snapshot.stepsBurn(day),
                snapshot.loggedWorkoutsKcal(day),
                p,
                snapshot.entries().items(snapshot.userId(), day).activities());
        Double total = input.activeKcal(p);
        List<String> notes = new ArrayList<>();
        activeNote(input, p).ifPresent(notes::add);
        return new Explanation(
                "energy.active",
                "Active burn",
                day,
                r(total),
                "kcal",
                activeFormula(p),
                activeWorked(input, p, total),
                List.of(
                        new Step("device", "Devices, all day", r(input.deviceActiveKcal()), "kcal"),
                        new Step("steps", "Steps", r(input.stepsKcal()), "kcal"),
                        new Step("logged", "Gym sessions and logged activity", r(input.loggedActiveKcal()), "kcal"),
                        new Step("workouts", "Workouts your devices recorded", r(input.deviceWorkoutsKcal()), "kcal"),
                        new Step("active", "Active burn", r(total), "kcal")),
                new WindowView("range:" + day + ".." + day, day, day, 1),
                1,
                Mix.of(ProvenanceMix.NONE),
                1,
                List.of(),
                settings(p, descriptions, keys),
                breakdown.summary(),
                notes,
                EngineSettings.hash(p),
                breakdown.parts());
    }

    private static String activeFormula(EngineParams p) {
        return switch (p.activeKcalSource()) {
            case HIGHEST -> "active = max(device, steps, logged)";
            case ADDED -> "active = max(steps + logged + device workouts, device)";
            case DEVICE -> "active = max(device, steps)";
            case LOGGED -> "active = max(logged, steps)";
            case DEVICE_WHEN_AVAILABLE -> "active = max(device, or logged without it, steps)";
        };
    }

    private static String activeWorked(DayInput input, EngineParams p, Double total) {
        if (input.activeOverridden()) {
            return "active = " + Fmt.kcal(total) + " (set by hand)";
        }
        String device = Fmt.kcal(input.deviceActiveKcal());
        String steps = Fmt.kcal(input.stepsKcal());
        String logged = Fmt.kcal(input.loggedActiveKcal());
        String result = " = " + Fmt.kcal(total);
        return switch (p.activeKcalSource()) {
            case HIGHEST -> "max(" + device + ", " + steps + ", " + logged + ")" + result;
            case ADDED ->
                "max(" + steps + " + " + logged + " + " + Fmt.kcal(input.deviceWorkoutsKcal()) + ", " + device + ")"
                        + result;
            case DEVICE -> "max(" + device + ", " + steps + ")" + result;
            case LOGGED -> "max(" + logged + ", " + steps + ")" + result;
            case DEVICE_WHEN_AVAILABLE ->
                "max(" + (input.deviceActiveKcal() != null ? device : logged) + ", " + steps + ")" + result;
        };
    }

    /** What was eaten, meal by meal, with macros (FR-TRD-08). */
    private Explanation intake(Snapshot snapshot, LocalDate day) {
        DayInput input = snapshot.inputs().get(day);
        DayRecord record = snapshot.records().get(day);
        List<DayItems.FoodItem> food =
                snapshot.entries().items(snapshot.userId(), day).food();
        app.relentless.stats.source.NutritionTotals n = record == null ? null : record.nutrition();
        Double kcal = n == null ? null : n.kcal();
        String summary;
        if (n == null) {
            summary = "Nothing eaten logged on " + Fmt.date(day) + " yet.";
        } else {
            String macros = EnergyParts.macros(n.proteinG(), n.carbsG(), n.fatG(), null);
            summary = "You've logged " + Fmt.kcal(kcal) + " kcal"
                    + (food.isEmpty() ? "" : " in " + food.size() + (food.size() == 1 ? " entry" : " entries"))
                    + (macros == null ? "." : ": " + macros.toLowerCase(java.util.Locale.ROOT) + ".");
        }
        List<Step> steps = n == null
                ? List.of()
                : List.of(
                        new Step("kcal", "Energy", r(n.kcal()), "kcal"),
                        new Step("protein", "Protein", r(n.proteinG()), "g"),
                        new Step("carbs", "Carbs", r(n.carbsG()), "g"),
                        new Step("fat", "Fat", r(n.fatG()), "g"),
                        new Step("sugar", "Sugar", r(n.sugarG()), "g"),
                        new Step("fibre", "Fibre", r(n.fibreG()), "g"),
                        new Step("alcohol", "Alcohol", r(n.alcoholStd()), "std drinks"));
        EngineParams p = snapshot.params();
        return new Explanation(
                "energy.intake",
                "Eaten",
                day,
                r(kcal),
                "kcal",
                "eaten = Σ kcal of the day's food and drink",
                food.isEmpty()
                        ? ""
                        : food.stream().map(f -> Fmt.kcal(f.kcal())).collect(java.util.stream.Collectors.joining(" + "))
                                + " = " + Fmt.kcal(kcal),
                steps,
                new WindowView("range:" + day + ".." + day, day, day, 1),
                input == null ? 0 : StatsApi.round(input.weight(p), 3),
                Mix.of(input == null ? ProvenanceMix.NONE : input.intakeMix().shares()),
                1,
                List.of(),
                List.of(),
                summary,
                List.of(),
                EngineSettings.hash(p),
                EnergyParts.food(food));
    }

    /** How the active burn was made up, for the balance's working (§5.4). */
    static java.util.Optional<String> activeNote(DayInput input, EngineParams p) {
        if (input == null || input.activeOverridden()) {
            return java.util.Optional.empty();
        }
        if (p.activeKcalSource() == app.relentless.engine.ActiveKcalSource.HIGHEST) {
            return highestNote(input);
        }
        if (p.activeKcalSource() != app.relentless.engine.ActiveKcalSource.ADDED) {
            return stepsFloorNote(input, p);
        }
        List<String> parts = new ArrayList<>();
        if (input.stepsKcal() != null) {
            parts.add("your steps' " + Fmt.kcal(input.stepsKcal()) + " kcal");
        }
        if (input.loggedActiveKcal() != null && input.loggedActiveKcal() > 0) {
            parts.add(Fmt.kcal(input.loggedActiveKcal()) + " kcal from gym sessions and logged activity");
        }
        if (input.deviceWorkoutsKcal() != null && input.deviceWorkoutsKcal() > 0) {
            parts.add(Fmt.kcal(input.deviceWorkoutsKcal()) + " kcal from workouts your devices recorded");
        }
        Double device = input.deviceActiveKcal();
        Double added = input.addedKcal();
        if (device != null && (added == null || device > added)) {
            return java.util.Optional.of("Active burn is your devices' all-day " + Fmt.kcal(device)
                    + " kcal, which is more than "
                    + (parts.isEmpty() ? "anything else recorded" : String.join(" plus ", parts))
                    + ", so it's the floor.");
        }
        if (parts.isEmpty()) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of("Active burn is " + String.join(", plus ", parts) + ".");
    }

    /**
     * For {@code device}, {@code logged} and {@code deviceWhenAvailable}: says so when the steps, a
     * floor under every source (FR-DEV-06), are what set the day's active burn.
     */
    private static java.util.Optional<String> stepsFloorNote(DayInput input, EngineParams p) {
        Double steps = input.stepsKcal();
        if (steps == null || input.activeOverridden()) {
            return java.util.Optional.empty();
        }
        Double chosen = p.activeKcalSource().pick(input.deviceActiveKcal(), input.loggedActiveKcal());
        if (chosen != null && chosen >= steps) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of("Active burn is your steps' " + Fmt.kcal(steps) + " kcal, since "
                + (chosen == null
                        ? "the chosen source has no figure for the day"
                        : "they're more than the chosen source's " + Fmt.kcal(chosen) + " kcal")
                + ". Steps are a floor under every source.");
    }

    /** The highest of the day's figures, named, for the balance's working (§5.4). */
    private static java.util.Optional<String> highestNote(DayInput input) {
        List<String> parts = new ArrayList<>();
        if (input.deviceActiveKcal() != null) {
            parts.add("your device's " + Fmt.kcal(input.deviceActiveKcal()) + " kcal");
        }
        if (input.stepsKcal() != null) {
            parts.add("your steps' " + Fmt.kcal(input.stepsKcal()) + " kcal");
        }
        if (input.loggedActiveKcal() != null) {
            parts.add(Fmt.kcal(input.loggedActiveKcal()) + " kcal from logged activities");
        }
        if (parts.size() < 2) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(
                "Active burn is the highest of " + String.join(", ", parts.subList(0, parts.size() - 1)) + " and "
                        + parts.getLast() + ", without adding them up.");
    }

    private Explanation smoothed(Snapshot snapshot, LocalDate day, Map<String, String> descriptions) {
        EngineParams p = snapshot.params();
        int n = p.energySmoothingDays();
        LocalDate from = day.minusDays(n - 1L);
        List<String> keys = List.of("energy.smoothingDays", "activity.activeKcalSource", "bmr.method");
        DayResult result = snapshot.timeline().on(day);
        List<InputDay> inputs = new ArrayList<>();
        List<Double> used = new ArrayList<>();
        ProvenanceMix mix = ProvenanceMix.NONE;
        double weights = 0;
        for (LocalDate d = from; !d.isAfter(day); d = d.plusDays(1)) {
            DayResult dr = snapshot.timeline().on(d);
            DayInput input = snapshot.inputs().get(d);
            boolean counted = dr != null && dr.balance() != null && dr.status().isComplete();
            if (counted) {
                used.add(dr.balance());
                mix = mix.plus(input.dayMix());
                weights += input.weight(p);
            }
            inputs.add(new InputDay(
                    d,
                    snapshot.status(d),
                    dr == null ? null : r(dr.balance()),
                    dr == null ? null : r(dr.intakeKcal()),
                    dr == null ? null : r(dr.activeKcal()),
                    dr == null ? null : dr.weighIn(),
                    dr == null ? null : r(dr.trendWeight()),
                    input == null ? 0 : r(input.weight(p)),
                    counted,
                    input == null ? "nothing logged" : source(input.dayMix())));
        }
        Double value = result == null ? null : r(result.balanceSmoothed());
        String worked = used.isEmpty()
                ? "No complete days in the window"
                : "("
                        + String.join(
                                " + ", used.stream().map(v -> Fmt.signed(v, 0)).toList()) + ") ÷ " + used.size() + " = "
                        + Fmt.kcal(value);
        List<String> notes = new ArrayList<>();
        if (used.size() < n) {
            notes.add((n - used.size()) + " of the " + n
                    + " days weren't complete (open or unlogged), so they're left out rather than counted as zero.");
        }
        String summary = "The smoothed deficit is the average daily energy balance over the last " + n
                + " days, like the old sheet's Deficit_av. "
                + (value == null
                        ? "There are no complete days in the window yet."
                        : "Over the " + n + " days to " + Fmt.date(day) + ", " + used.size()
                                + " complete days averaged " + Fmt.kcal(value) + " kcal a day.");
        return new Explanation(
                "energy.balanceSmoothed",
                "Smoothed deficit",
                day,
                value,
                "kcal",
                "smoothed = Σ balance ÷ complete days, over energy.smoothingDays",
                worked,
                List.of(
                        new Step("N", "Window", (double) n, "days"),
                        new Step("days", "Complete days", (double) used.size(), "days"),
                        new Step("smoothed", "Smoothed deficit", value, "kcal")),
                new WindowView("last:" + n + "@" + day, from, day, n),
                StatsApi.round(Math.min(1, weights / n), 3),
                Mix.of(mix),
                used.size(),
                inputs,
                settings(p, descriptions, keys),
                summary,
                notes,
                EngineSettings.hash(p));
    }

    private Explanation trend(Snapshot snapshot, String figure, LocalDate day, Map<String, String> descriptions) {
        EngineParams p = snapshot.params();
        String key = Metrics.measurementKey(figure).orElseThrow();
        boolean ewma = p.trendMethod().equals("ewma");
        List<String> keys =
                ewma ? List.of("trend.method", "trend.weightAlpha") : List.of("trend.method", "trend.windowDays");
        MetricSeries trend =
                metrics.series(figure, snapshot, snapshot.earliest().orElse(day), day);
        List<Reading> readings = Reading.firstPerDay(snapshot.readings(key));
        Double today =
                trend.values().isEmpty() || !trend.values().getLast().date().equals(day)
                        ? null
                        : trend.values().getLast().value();
        Double yesterday = trend.values().stream()
                .filter(v -> v.date().equals(day.minusDays(1)))
                .map(DailyValue::value)
                .findFirst()
                .orElse(null);
        Reading todays = readings.stream()
                .filter(rd -> rd.date().equals(day))
                .findFirst()
                .orElse(null);
        int lookBack = ewma ? 14 : p.trendWindowDays();
        LocalDate from = day.minusDays(lookBack - 1L);
        List<InputDay> inputs = new ArrayList<>();
        int used = 0;
        for (Reading reading : readings) {
            if (!reading.date().isBefore(from) && !reading.date().isAfter(day)) {
                used++;
                inputs.add(new InputDay(
                        reading.date(),
                        snapshot.status(reading.date()),
                        reading.value(),
                        null,
                        null,
                        reading.value(),
                        trend.values().stream()
                                .filter(v -> v.date().equals(reading.date()))
                                .map(v -> r(v.value()))
                                .findFirst()
                                .orElse(null),
                        reading.provenance().weight(p),
                        true,
                        reading.provenance().name().toLowerCase(java.util.Locale.ROOT)));
            }
        }
        String formula;
        String worked;
        if (ewma) {
            formula = "T = T(yesterday) + α × (W − T(yesterday)) on days with a reading; otherwise T = T(yesterday)";
            worked = todays == null || yesterday == null
                    ? "No reading on " + Fmt.date(day) + ", so T = " + Fmt.kg(today)
                    : "T = " + Fmt.kg(yesterday) + " + " + Fmt.number(p.trendWeightAlpha(), 2) + " × ("
                            + Fmt.kg(todays.value()) + " − " + Fmt.kg(yesterday) + ") = " + Fmt.kg(today);
        } else {
            formula = "T = mean of the readings in the last trend.windowDays days";
            worked = "T = mean of " + used + " readings = " + Fmt.kg(today);
        }
        String summary = (ewma
                        ? "The trend smooths out day-to-day swings (water, food in transit) so the direction shows. Each reading moves it "
                                + Fmt.percent(p.trendWeightAlpha())
                                + " of the way towards the new value; on days without one it holds."
                        : "The trend is the average of your readings over the last " + p.trendWindowDays() + " days.")
                + (today == null
                        ? ""
                        : " On " + Fmt.date(day) + " it's " + Fmt.kg(today) + " "
                                + (trend.unit() == null ? "" : trend.unit()) + ".");
        return new Explanation(
                figure,
                trend.label(),
                day,
                r(today),
                trend.unit(),
                formula,
                worked,
                List.of(
                        new Step("T(yesterday)", "Yesterday's trend", r(yesterday), trend.unit()),
                        new Step("W", "Today's reading", todays == null ? null : todays.value(), trend.unit()),
                        new Step(
                                ewma ? "α" : "N",
                                ewma ? "Smoothing" : "Window",
                                ewma ? p.trendWeightAlpha() : p.trendWindowDays(),
                                null),
                        new Step("T", "Trend", r(today), trend.unit())),
                new WindowView("last:" + lookBack + "@" + day, from, day, lookBack),
                StatsApi.round(trend.coverage(new ResolvedWindow("last:" + lookBack, from, day), snapshot.today()), 3),
                Mix.of(trend.mix()),
                used,
                inputs,
                settings(p, descriptions, keys),
                summary,
                List.of(),
                EngineSettings.hash(p));
    }

    private Explanation aggregate(Snapshot snapshot, String metric, Window window, Aggregation aggregation) {
        StatsApi.StatResponse stat = stats.stat(snapshot, metric, window, aggregation, true);
        ResolvedWindow resolved = snapshot.resolve(window);
        MetricSeries series = metrics.series(metric, snapshot, resolved.from(), resolved.to());
        List<DailyValue> complete = series.complete();
        String unit = stat.unit() == null ? "" : " " + stat.unit();
        String formula = switch (aggregation) {
            case SUM -> "Σ values";
            case MEAN -> "Σ values ÷ days with a value";
            case MEDIAN -> "the middle value";
            case MIN -> "the lowest value";
            case MAX -> "the highest value";
            case COUNT -> "days with a value";
            case FIRST -> "the first value";
            case LAST -> "the last value";
            case DELTA -> "last − first";
            case PER_WEEK -> "Σ values ÷ (days in window ÷ 7)";
            case SLOPE -> "least-squares change per day × 7";
        };
        double sum = complete.stream().mapToDouble(DailyValue::value).sum();
        String worked = switch (aggregation) {
            case MEAN -> Fmt.number(sum, 1) + " ÷ " + complete.size() + " = " + Fmt.number(stat.value(), 1);
            case SUM -> "= " + Fmt.number(sum, 1);
            case PER_WEEK -> Fmt.number(sum, 1) + " ÷ (" + resolved.days() + " ÷ 7) = " + Fmt.number(stat.value(), 2);
            default -> "= " + Fmt.number(stat.value(), 2);
        };
        List<InputDay> inputs = series.values().stream()
                .map(v -> new InputDay(
                        v.date(),
                        snapshot.status(v.date()),
                        r(v.value()),
                        null,
                        null,
                        null,
                        null,
                        r(series.dayWeights().getOrDefault(v.date(), 0.0)),
                        !v.partial(),
                        v.reconstructed() ? "filled in later" : source(v.mix())))
                .toList();
        List<String> notes = new ArrayList<>();
        long partial = series.values().stream().filter(DailyValue::partial).count();
        if (partial > 0) {
            notes.add("Open days are shown but not counted, because they may still change.");
        }
        if (!stat.available()) {
            notes.add("This metric has no data source yet.");
        }
        String summary = series.label() + ", " + aggregation.key() + " over " + resolved.days() + " days from "
                + Fmt.date(resolved.from()) + " to " + Fmt.date(resolved.to()) + ": "
                + (stat.value() == null
                        ? "no data, so no value (missing days are never counted as zero)."
                        : Fmt.number(stat.value(), 1) + unit + ", from " + complete.size() + " days with data.");
        return new Explanation(
                "aggregate",
                series.label() + " (" + aggregation.key() + ")",
                resolved.to(),
                stat.value(),
                stat.unit(),
                formula,
                worked,
                List.of(
                        new Step("n", "Days with a value", (double) complete.size(), "days"),
                        new Step("value", series.label(), stat.value(), stat.unit())),
                stat.window(),
                stat.coverage(),
                stat.provenanceMix(),
                stat.daysUsed(),
                inputs,
                List.of(),
                summary,
                notes,
                stat.paramsHash());
    }

    /**
     * An estimate's working (FR-MEAS-06): the equation with the day's numbers, each input with the
     * day it was measured, the likely range, and where the equation comes from.
     */
    private Explanation estimate(Snapshot snapshot, EstimateCatalog.Equation equation, LocalDate day) {
        String label = equation.label() + " (estimated)";
        Estimates.Point point = Metrics.estimatePoints(equation, snapshot).stream()
                .filter(p -> !p.date().isAfter(day))
                .reduce((a, b) -> b)
                .orElse(null);
        List<String> sourceNotes = new ArrayList<>();
        sourceNotes.add("From " + equation.source()
                + (equation.sourceNote() == null
                        ? "."
                        : ". " + equation.sourceNote().strip()));
        if (equation.population() != null) {
            sourceNotes.add(equation.population().strip());
        }
        if (point == null) {
            List<String> needed = equation.measurementInputs().stream()
                    .map(EstimateService::label)
                    .map(l -> l.toLowerCase(java.util.Locale.ROOT))
                    .toList();
            return new Explanation(
                    equation.metric(),
                    label,
                    day,
                    null,
                    equation.unit(),
                    "",
                    "",
                    List.of(),
                    new WindowView("range:" + day + ".." + day, day, day, 1),
                    0,
                    Mix.of(ProvenanceMix.NONE),
                    0,
                    List.of(),
                    List.of(),
                    equation.about().strip() + " There's no estimate yet: it needs " + String.join(" and ", needed)
                            + " measured on the same day.",
                    sourceNotes,
                    EngineSettings.hash(snapshot.params()));
        }
        int places = equation.decimals();
        String unit = equation.unit();
        List<Step> steps = new ArrayList<>();
        List<BreakdownPart> parts = new ArrayList<>();
        StringBuilder formula = new StringBuilder();
        StringBuilder worked = new StringBuilder();
        if (equation.form() == EstimateCatalog.Form.RATIO) {
            Estimates.Term top = point.terms().get(0);
            Estimates.Term bottom = point.terms().get(1);
            formula.append(EstimateService.label(top.input()))
                    .append(" ÷ ")
                    .append(EstimateService.label(bottom.input()));
            worked.append(Fmt.number(top.value(), 1))
                    .append(" ÷ ")
                    .append(Fmt.number(bottom.value(), 1))
                    .append(" = ")
                    .append(Fmt.number(point.value(), places));
            for (Estimates.Term t : point.terms()) {
                steps.add(new Step(
                        EstimateService.label(t.input()), measured(t), t.value(), EstimateService.unit(t.input())));
            }
        } else {
            boolean first = true;
            for (Estimates.Term t : point.terms()) {
                String name = EstimateService.label(t.input()).toLowerCase(java.util.Locale.ROOT);
                String coefficient = coefficient(t.coefficient());
                String sign = t.coefficient() < 0 ? "− " : first ? "" : "+ ";
                formula.append(first ? "" : " ")
                        .append(sign)
                        .append(coefficient)
                        .append(" × ")
                        .append(name);
                worked.append(first ? "" : " ")
                        .append(sign)
                        .append(coefficient)
                        .append(" × ")
                        .append(Fmt.number(t.value(), 1));
                steps.add(new Step(
                        EstimateService.label(t.input()), measured(t), r(t.value()), EstimateService.unit(t.input())));
                parts.add(new BreakdownPart(
                        (t.coefficient() < 0 ? "− " : "") + coefficient + " × " + name,
                        Fmt.number(t.value(), 1) + " " + EstimateService.unit(t.input())
                                + (t.measuredOn() == null ? "" : " on " + Fmt.date(t.measuredOn())),
                        r(t.contribution()),
                        unit,
                        1,
                        null));
                first = false;
            }
            String constant = coefficient(point.constant());
            String sign = point.constant() < 0 ? "− " : "+ ";
            formula.append(" ").append(sign).append(constant);
            worked.append(" ").append(sign).append(constant).append(" = ").append(Fmt.number(point.value(), places));
            parts.add(new BreakdownPart("Constant", null, r(point.constant()), unit, 1, null));
            parts.addFirst(new BreakdownPart(label, Fmt.date(point.date()), r(point.value()), unit, 0, null));
        }
        List<String> notes = new ArrayList<>();
        if (point.low() != null && point.high() != null) {
            notes.add("Likely between " + Fmt.number(point.low(), places) + " and " + Fmt.number(point.high(), places)
                    + " " + unit + "."
                    + (equation.errorNote() == null
                            ? ""
                            : " " + equation.errorNote().strip()));
        }
        for (Estimates.Caution caution : point.cautions()) {
            notes.add(
                    switch (caution) {
                        case OUTSIDE_AGES ->
                            "You're older than the people the equation was made for, so it may be less accurate.";
                        case OUTSIDE_BMIS ->
                            "Your BMI is outside the range the equation was made for, so it may be less accurate.";
                        case BELOW_ZERO ->
                            "The equation gave less than zero, which means very little; it's shown as zero.";
                    });
        }
        if (equation.lowersWithMuscle() != null) {
            notes.add(
                    "Your " + EstimateService.label(equation.lowersWithMuscle()).toLowerCase(java.util.Locale.ROOT)
                            + " stands in for fat under the skin, so muscle gained there lowers the estimate with no change"
                            + " in visceral fat.");
        }
        notes.addAll(sourceNotes);
        notes.add("It's an estimate from tape measurements, not a scan, and it's never saved as a measurement.");
        return new Explanation(
                equation.metric(),
                label,
                point.date(),
                r(point.value()),
                unit,
                formula.toString(),
                worked.toString(),
                steps,
                new WindowView("range:" + point.date() + ".." + point.date(), point.date(), point.date(), 1),
                1,
                Mix.of(ProvenanceMix.of(Provenance.ESTIMATED, 1)),
                1,
                List.of(),
                List.of(),
                equation.about().strip(),
                notes,
                EngineSettings.hash(snapshot.params()),
                parts);
    }

    /** A coefficient as the source gives it, without its sign: 6, 4.41, 92.713. */
    private static String coefficient(double value) {
        return java.math.BigDecimal.valueOf(Math.abs(value))
                .stripTrailingZeros()
                .toPlainString();
    }

    private static String measured(Estimates.Term t) {
        return t.measuredOn() == null ? "From your profile" : "Measured on " + Fmt.date(t.measuredOn());
    }

    private Explanation empty(
            Snapshot snapshot,
            String figure,
            String label,
            LocalDate day,
            String unit,
            Map<String, String> descriptions,
            List<String> keys,
            String summary) {
        return new Explanation(
                figure,
                label,
                day,
                null,
                unit,
                "",
                "",
                List.of(),
                new WindowView("range:" + day + ".." + day, day, day, 1),
                0,
                Mix.of(ProvenanceMix.NONE),
                0,
                List.of(),
                settings(snapshot.params(), descriptions, keys),
                summary,
                List.of(),
                EngineSettings.hash(snapshot.params()));
    }

    private static List<SettingUsed> settings(
            EngineParams params, Map<String, String> descriptions, List<String> keys) {
        Map<String, Object> values = params.asSettings();
        return keys.stream()
                .map(k -> new SettingUsed(k, values.get(k), descriptions.getOrDefault(k, "")))
                .toList();
    }

    private static String priorLabel(Prior prior) {
        if (prior == null) {
            return "Starting estimate (none)";
        }
        return prior.source() == Prior.Source.START_KCAL
                ? "Starting estimate (bmr.startKcal)"
                : "Starting estimate (Mifflin–St Jeor × bmr.priorFactor)";
    }

    private static String gapText(BmrPoint.Gap gap) {
        return switch (gap) {
            case NONE -> "";
            case NO_COMPLETE_DAYS -> "no logged days in the window";
            case NO_WEIGH_INS -> "no weigh-ins in the window, so the weight change can't be seen";
            case NO_TREND_SPAN -> "weigh-ins only started today, so there's no change to measure yet";
        };
    }

    private static String source(ProvenanceMix mix) {
        ProvenanceMix shares = mix.shares();
        if (shares.isEmpty()) {
            return "no entries";
        }
        List<String> parts = new ArrayList<>();
        if (shares.precise() > 0) {
            parts.add(Fmt.percent(shares.precise()) + " precise");
        }
        if (shares.estimated() > 0) {
            parts.add(Fmt.percent(shares.estimated()) + " estimated");
        }
        if (shares.reconstructed() > 0) {
            parts.add(Fmt.percent(shares.reconstructed()) + " filled in later");
        }
        return String.join(", ", parts);
    }

    private static Double r(Double value) {
        return StatsService.round(value);
    }
}
