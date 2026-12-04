package app.relentless.stats;

import app.relentless.engine.BmrPoint;
import app.relentless.engine.BmrPoint.Plausibility;
import app.relentless.engine.EngineParams;
import app.relentless.engine.Prior;
import app.relentless.stats.ExplainApi.BmrEquation;
import app.relentless.stats.ExplainApi.Step;
import app.relentless.stats.RestingBurnFacts.Days;
import app.relentless.stats.RestingBurnFacts.Sheet;
import app.relentless.stats.RestingBurnFacts.Terms;
import app.relentless.stats.RestingBurnFacts.Told;
import java.util.ArrayList;
import java.util.List;

/**
 * The resting burn sheet for the earlier method, {@code windowed} (SPEC §5.3): the weight trend's
 * change over a fixed number of days. Kept so the two methods can be compared in a preview.
 */
final class RestingBurnWindowed {

    /**
     * For the {@code windowed} method: a daily balance from the weight change at least this big
     * (about 0.45 kg a week) is fast enough to name as the likely cause when a sum is out of range.
     */
    private static final double FAST_CHANGE_KCAL = 500;

    static final String WINDOWED_FORMULA = String.join(
            "\n",
            "eaten − (resting + active) = weight change",
            "coverage = Σ w(day) ÷ N",
            "sum = Ī − Ā − ρ × ΔT ÷ days",
            "sum used = sum, held to the expected range",
            "λ = min(1, coverage ÷ minCoverage)",
            "B_raw = λ × sum used + (1 − λ) × starting figure",
            "B = B(yesterday) + β × (B_raw − B(yesterday))");

    private RestingBurnWindowed() {}

    static Sheet windowedSheet(BmrPoint b, EngineParams p, Terms terms, Days days, Told told) {
        List<String> notes = new ArrayList<>(windowedNotes(b, p, terms));
        if (b.prior() == null) {
            notes.add(RestingBurnNotes.noStartingFigureNote(!days.profileComplete() || days.weighedBefore()));
        }
        return new Sheet(windowedWhy(b, p, terms, days, told), windowedNext(b), notes, List.of(), null);
    }

    private static List<String> windowedWhy(BmrPoint b, EngineParams p, Terms terms, Days days, Told told) {
        String moved = b.previous() == null || b.estimate() == null
                ? ""
                : ": " + told.day() + " it went from " + Fmt.kcal(b.previous()) + " to " + Fmt.kcal(b.estimate());
        if (b.observed() == null) {
            String first = RestingBurnWords.capitalised(RestingBurnWords.gapText(b.gap(), false)) + ".";
            if (b.estimate() == null) {
                return List.of(first, RestingBurnWhy.standsLine(b, days));
            }
            return List.of(first, "So it moves towards your starting figure" + moved + ".");
        }
        String first = "Looking back " + b.windowDays() + " days, your logged days and weight trend say "
                + Fmt.kcal(terms.resting()) + " on their own"
                + (b.held() ? ", outside the expected range, so that counts as " + Fmt.kcal(terms.used()) + "." : ".");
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
            return "Log the whole day from here on, snacks and drinks too. If you already do, check for activity"
                    + " counted twice.";
        }
        if (b.plausibility() == Plausibility.ABOVE_BAND || b.held()) {
            return "Log any exercise that isn't being recorded, and check for food logged twice.";
        }
        return switch (b.gap()) {
            case NO_WEIGH_INS, NO_TREND_SPAN, ONE_WEIGH_IN, JUMP -> "Weigh in, and again in a few days.";
            case NO_COMPLETE_DAYS, LOGGED_APART -> "Log what you eat on the days it looks back over.";
            case NONE ->
                b.leaningOnPrior()
                        ? "Log more of the days it looks back over, so it rests on your own data."
                        : "Nothing you need to do: it keeps itself up to date as you weigh in and log.";
        };
    }

    private static List<String> windowedNotes(BmrPoint b, EngineParams p, Terms terms) {
        List<String> notes = new ArrayList<>();
        if (b.leaningOnPrior() && b.prior() != null) {
            notes.add("Mixed with your starting figure: " + Fmt.percent(b.coverage()) + " of the last "
                    + b.windowDays() + " days are logged, under the " + Fmt.percent(p.bmrMinCoverage())
                    + " it takes for what the days say to count in full, so " + Fmt.percent(1 - b.lambda())
                    + " comes from your starting figure of "
                    + Fmt.kcal(b.prior().kcal()) + ".");
        }
        if (b.held()) {
            notes.add(windowedHeldNote(b, terms));
        } else if (RestingBurnWords.flag(b) != null) {
            notes.add(Fmt.kcal(b.estimate()) + " looks too "
                    + (b.plausibility() == Plausibility.BELOW_BAND ? "low" : "high") + ": about "
                    + Fmt.kcal(RestingBurnWords.toTen(b.bandLow())) + " to "
                    + Fmt.kcal(RestingBurnWords.toTen(b.bandHigh()))
                    + " is expected from your starting figure. It's flagged, not corrected.");
        }
        return notes;
    }

    /** Why what the days say was held to the expected range, naming what drove it. */
    private static String windowedHeldNote(BmrPoint b, Terms terms) {
        boolean below = b.observed() < b.observedUsed();
        StringBuilder text = new StringBuilder("These days say ")
                .append(Fmt.kcal(terms.resting()))
                .append(", ")
                .append(below ? "below" : "above")
                .append(" the expected range of ")
                .append(Fmt.kcal(b.bandLow()))
                .append(" to ")
                .append(Fmt.kcal(b.bandHigh()))
                .append(", so that counts as ")
                .append(Fmt.kcal(terms.used()))
                .append(". ");
        boolean weightDriven = b.impliedBalance() != null
                && Math.abs(b.impliedBalance()) >= FAST_CHANGE_KCAL
                && (b.impliedBalance() > 0) == below;
        if (weightDriven) {
            text.append("Your weight trend ")
                    .append(b.weightChange() > 0 ? "rose " : "fell ")
                    .append(BodyUnit.weight(Math.abs(Explainer.r2(b.weightChange())), 2))
                    .append(" in ")
                    .append(Fmt.count(b.periodDays(), "day"))
                    .append(", which is ")
                    .append(Fmt.kcal(Math.abs(terms.change())))
                    .append(
                            " kcal a day. A change that fast is more often water, a different scale or few weigh-ins than ")
                    .append(b.impliedBalance() > 0 ? "fat gained" : "fat lost")
                    .append(".");
        } else if (below) {
            text.append("That usually means food that wasn't logged, or activity counted twice.");
        } else {
            text.append("That usually means food logged twice, or activity that wasn't recorded.");
        }
        return text.toString();
    }

    static BmrEquation windowedEquation(BmrPoint b, EngineParams p, Terms terms) {
        boolean sum = b.observed() != null;
        boolean known = terms.eaten() != null || terms.change() != null;
        if (!known) {
            return RestingBurnPictures.nothingKnown();
        }
        return new BmrEquation(
                "An average day, " + Fmt.range(b.windowFrom(), b.date()),
                terms.eaten(),
                sum ? terms.resting() : null,
                terms.active(),
                b.weightChange() == null ? null : terms.change(),
                "resting, these days",
                true,
                RestingBurnPictures.RESTING_ISNT_MEASURED
                        + (sum && b.estimate() != null
                                ? " Over these days alone that's " + Fmt.kcal(terms.resting()) + ". Your resting burn, "
                                        + Fmt.kcal(b.estimate()) + ", moves towards that a step each day."
                                : ""),
                RestingBurnPictures.weightLine(b, p, terms));
    }

    static List<String> windowedWorked(BmrPoint b, EngineParams p, Terms terms) {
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
            worked.add("sum: none (" + RestingBurnWords.gapText(b.gap(), false) + ")");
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

    static List<Step> windowedSteps(BmrPoint b, EngineParams p, Terms terms) {
        Prior prior = b.prior();
        return List.of(
                new Step("N", "Days it looks back", (double) b.windowDays(), "days"),
                new Step(
                        "Σw",
                        "Days logged, weighted by how they were logged",
                        RestingBurnWords.r(b.weightSum()),
                        "days"),
                new Step("coverage", "Share of those days logged", RestingBurnWords.r(b.coverage()), null),
                new Step("Ī", "Eaten, a day", terms.eaten(), "kcal"),
                new Step("Ā", "Active burn, a day", terms.active(), "kcal"),
                new Step("ΔT", "Change in weight trend", RestingBurnWords.r(b.weightChange()), "kg"),
                new Step(
                        "days",
                        "Days the change covers",
                        b.periodDays() == null ? null : b.periodDays().doubleValue(),
                        "days"),
                new Step("ρ", "Energy in a " + BodyUnit.word(), (double) p.bmrKcalPerKg(), "kcal/kg"),
                new Step("ρΔT÷days", "Weight change, a day", terms.change(), "kcal"),
                new Step("sum", "These days on their own", terms.resting(), "kcal"),
                new Step("sum used", "The same as it counts", terms.used(), "kcal"),
                new Step("prior", priorLabel(prior), prior == null ? null : RestingBurnWords.r(prior.kcal()), "kcal"),
                new Step("λ", "How much of the mix is these days", RestingBurnWords.r(b.lambda()), null),
                new Step("B_raw", "These days mixed with the starting figure", RestingBurnWords.r(b.raw()), "kcal"),
                new Step("β", "How far it moves each day", p.bmrSmoothingBeta(), null),
                new Step("B(yesterday)", "Resting burn the day before", RestingBurnWords.r(b.previous()), "kcal"),
                new Step("B", "Resting burn", RestingBurnWords.r(b.estimate()), "kcal"));
    }

    private static String priorLabel(Prior prior) {
        if (prior == null) {
            return "Starting figure (none)";
        }
        return prior.source() == Prior.Source.START_KCAL
                ? "Starting figure, set by you"
                : "Starting figure, from your height, weight, age and sex";
    }
}
