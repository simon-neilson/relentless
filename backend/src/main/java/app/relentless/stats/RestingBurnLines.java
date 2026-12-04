package app.relentless.stats;

import app.relentless.engine.BmrPoint;
import app.relentless.engine.BmrPoint.FastChange;
import app.relentless.engine.BmrPoint.Segment;
import app.relentless.engine.EngineParams;
import app.relentless.engine.EvidenceBmr;
import app.relentless.engine.Prior;
import app.relentless.stats.ExplainApi.Step;
import app.relentless.stats.RestingBurnFacts.Days;
import app.relentless.stats.RestingBurnFacts.Terms;
import app.relentless.stats.RestingBurnFacts.Told;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The full working for resting burn's default method (FR-TRD-06): the sums with the person's numbers
 * in them, one to a line, and every number they use by its plain name.
 */
final class RestingBurnLines {

    private RestingBurnLines() {}

    /** Whether the fast change is the one these days' own weigh-ins show, not one from just before them. */
    private static boolean ownChange(BmrPoint b, FastChange fast) {
        return fast.from().equals(b.periodFrom()) && fast.to().equals(b.periodTo());
    }

    /** A give or take in whole kcal, with what the sheet shows it as when that's a different number. */
    private static String shown(Double sd) {
        return shown(sd, true);
    }

    /**
     * A give or take in whole kcal.
     *
     * @param onTheSheet whether the sheet shows it, to the nearest 10; one it leaves out isn't said
     *     to be "shown as" anything
     */
    private static String shown(Double sd, boolean onTheSheet) {
        String exact = Fmt.kcal(sd);
        String rounded = RestingBurnWords.give(sd);
        return !onTheSheet || exact.equals(rounded) ? exact : exact + ", shown as " + rounded;
    }

    static List<String> actualsWorked(BmrPoint b, EngineParams p, Terms terms, Told told) {
        List<String> worked = new ArrayList<>();
        // In the body-weight unit (FR-MEAS-02): kcal in a pound, and the pounds, where it's lb.
        String rho = Fmt.number(BodyUnit.per(p.bmrKcalPerKg()), 0);
        String unit = BodyUnit.symbol();
        boolean line = b.weightChange() != null && b.periodDays() != null && b.periodDays() > 0;
        String days = line ? Fmt.count(b.periodDays(), "day") : "";
        if (line && terms.change() != null) {
            worked.add("weight change = " + rho + " × "
                    + Fmt.signed(Explainer.r2(BodyUnit.of(b.weightChange())), 2) + " " + unit + " ÷ "
                    + days + " = " + Fmt.kcal(terms.change()) + " kcal a day");
        }
        if (b.observed() == null) {
            worked.add("these days on their own: nothing yet (" + RestingBurnWords.gapText(b.gap(), true) + ")");
            if (b.estimate() == null) {
                worked.add("resting burn: none yet");
            } else if (b.checked() == null && b.prior() != null) {
                // Nothing has counted yet, so it's the starting figure as it stands that day.
                worked.add("resting burn = " + RestingBurnWords.startingFigure(b) + " = " + Fmt.kcal(b.estimate()));
            } else {
                worked.add("resting burn = " + Fmt.kcal(b.estimate()) + ", unchanged");
            }
            return worked;
        }
        // An answer below zero is said to be impossible on the line that gives it, as the sheet says it.
        boolean belowZero = RestingBurnSum.belowZero(terms);
        boolean flagged = RestingBurnWords.flag(b) != null;
        worked.add(RestingBurnWords.these(b) + " on their own = " + Fmt.kcal(terms.eaten()) + " − "
                + Fmt.kcal(terms.active()) + " − " + Fmt.signed(terms.change(), 0) + " = " + Fmt.kcal(terms.resting())
                + (belowZero ? ", " + RestingBurnWords.CANT_BE_RIGHT : ""));
        List<Segment> segments = b.segments();
        String reach = segments.size() == 1
                ? days
                : "√("
                        + String.join(
                                " + ",
                                segments.stream().map(s -> s.days() + "²").toList())
                        + ") days";
        // The swing as the table below gives it, so the two can't differ in the last place.
        worked.add("give or take from the weigh-ins = " + rho + " × √2 × "
                + Fmt.number(StatsApi.round(BodyUnit.of(b.weighInSwing()), 3), 3) + " " + unit + " ÷ " + reach + " = "
                + Fmt.kcal(b.observedSdWeighIns()));
        List<Double> parts = new ArrayList<>(List.of(b.observedSdWeighIns()));
        if (RestingBurnSum.part(b.observedSdDays()) > 0) {
            double swing = EvidenceBmr.daySwing(b.previous(), b.observed(), p);
            worked.add("give or take from days not logged = " + Fmt.kcal(swing) + " × √(1 ÷ "
                    + Fmt.number(b.weightSum(), b.weightSum() == Math.rint(b.weightSum()) ? 0 : 1) + " − 1 ÷ "
                    + b.periodDays() + ") = " + Fmt.kcal(b.observedSdDays()));
            parts.add(b.observedSdDays());
        }
        if (RestingBurnSum.part(b.observedSdFast()) > 0) {
            FastChange fast = b.fastChange();
            // Where the kilos are from, when it's a change seen just before these days.
            String from = ownChange(b, fast) ? "" : " (the change from " + Fmt.range(fast.from(), fast.to()) + ")";
            worked.add("give or take from a fast change = " + rho + " × ("
                    + Fmt.number(BodyUnit.of(Math.abs(fast.change())), 2) + " − "
                    + Fmt.number(BodyUnit.of(fast.fastest()), 2) + ") " + unit + " ÷ " + days + " = "
                    + Fmt.kcal(b.observedSdFast())
                    + from);
            parts.add(b.observedSdFast());
        }
        worked.add("give or take, " + RestingBurnWords.these(b) + " = "
                + (parts.size() == 1
                        ? ""
                        : "√("
                                + String.join(
                                        " + ",
                                        parts.stream()
                                                .map(sd -> Fmt.kcal(sd) + "²")
                                                .toList())
                                + ") = ")
                // The sheet gives the days' own answer a give or take only where it stands as a reading.
                + shown(b.observedSd(), !b.held() && !flagged && !belowZero));
        if (b.estimate() == null) {
            worked.add(
                    b.observed() <= 0
                            ? "resting burn: none yet (what " + RestingBurnWords.these(b) + " say can't be right, and"
                                    + " there's no usual figure to go by instead)"
                            : "resting burn: none yet (that give or take is over "
                                    + Fmt.percent(EvidenceBmr.FIRST_SUM_SHARE) + " of " + Fmt.kcal(terms.resting())
                                    + ", and there's no usual figure to set it against)");
            return worked;
        }
        Double before = RestingBurnSum.previousSd(b);
        Double uncut = RestingBurnSum.uncutShare(b);
        if (b.previous() == null || before == null || uncut == null) {
            worked.add("resting burn = " + Fmt.kcal(b.estimate()) + ": what " + RestingBurnWords.these(b)
                    + " say, with no usual figure to set it against");
            worked.add("give or take = " + shown(b.estimateSd()));
            return worked;
        }
        worked.add(told.before() + ": resting burn " + Fmt.kcal(b.previous()) + ", give or take "
                + (flagged ? Fmt.kcal(before) : shown(before)));
        if (b.freshDays() <= 0) {
            worked.add("how far it moves = 0: " + RestingBurnWords.these(b)
                    + (b.periodDays() == 1 ? " has" : " have all") + " been counted already");
            worked.add("resting burn = " + Fmt.kcal(b.estimate()) + ", unchanged");
            if (!flagged) {
                worked.add("give or take = " + shown(b.estimateSd()));
            }
            return worked;
        } else {
            // Far from the figure, this is only how far it would move: the next line cuts it, and the
            // working never gives two answers under one name.
            boolean far = RestingBurnSum.far(b);
            worked.add((far ? "how far it would move = " : "how far it moves = ") + Fmt.kcal(before) + "² ÷ ("
                    + Fmt.kcal(before) + "² + " + Fmt.kcal(b.observedSd()) + "² × " + days + " ÷ "
                    + Fmt.count(b.freshDays(), "day") + " not counted before) = " + RestingBurnWords.share(uncut));
            if (far) {
                double usual = Math.hypot(before, b.observedSdWeighIns());
                double reachKcal = EvidenceBmr.FADE_SDS * usual;
                double away = Math.abs(b.observed() - b.previous());
                worked.add("a long way off: " + Fmt.kcal(away) + " from " + Fmt.kcal(b.previous()) + ", past "
                        + Fmt.number(EvidenceBmr.FADE_SDS, 0) + " × √(" + Fmt.kcal(before) + "² + "
                        + Fmt.kcal(b.observedSdWeighIns()) + "²) = " + Fmt.kcal(reachKcal)
                        + ", so how far it moves is cut by ("
                        + Fmt.kcal(reachKcal) + " ÷ " + Fmt.kcal(away) + ")² to " + RestingBurnWords.share(b.lambda()));
                if (b.held()) {
                    worked.add("too far to take at its word: it's past " + Fmt.number(EvidenceBmr.HOLD_SDS, 0)
                            + " × that √, " + Fmt.kcal(EvidenceBmr.HOLD_SDS * usual));
                }
            }
        }
        worked.add("resting burn = " + Fmt.kcal(b.previous()) + " + " + RestingBurnWords.share(b.lambda()) + " × ("
                + Fmt.kcal(terms.resting()) + " − " + Fmt.kcal(b.previous()) + ") = " + Fmt.kcal(b.estimate()));
        // A flagged figure has no give or take to end on: what's behind it can't be taken at its word.
        if (!flagged) {
            worked.add("give or take = " + Fmt.kcal(before) + " × √(1 − " + RestingBurnWords.share(b.lambda()) + ") = "
                    + shown(b.estimateSd()));
        }
        return worked;
    }

    /**
     * Every number the working uses, in the order it uses them, each named in plain words. A number
     * there isn't one of is left out, not listed as blank.
     */
    static List<Step> actualsSteps(BmrPoint b, EngineParams p, Terms terms, Days days, Told told) {
        Prior prior = b.prior();
        boolean sum = b.observed() != null;
        long inLookBack = days.used().stream()
                        .filter(reading -> !reading.date().isBefore(b.windowFrom()))
                        .count()
                + days.leftOut().size();
        boolean reachesBack = b.periodFrom() != null && b.periodFrom().isBefore(b.windowFrom());
        List<Step> steps = new ArrayList<>();
        steps.add(step("Days it looks back", (double) b.windowDays(), "days"));
        steps.add(step("Weigh-ins in those days", (double) inLookBack, null));
        if (!b.segments().isEmpty()) {
            steps.add(step("Weigh-ins the weight change is read from", (double) b.weighIns(), null));
            steps.add(step(
                    reachesBack
                            ? "Days the weight change is read over, back to the weigh-in before those days"
                            : "Days the weight change is read over",
                    b.periodDays().doubleValue(),
                    "days"));
            steps.add(step(
                    days.filledLater() > 0 ? "Of those, logged and not filled in later" : "Of those, logged",
                    (double) (sum ? b.daysUsed() : days.loggedAtTheTime()),
                    "days"));
        }
        steps.add(step("Eaten, a day", sum ? terms.eaten() : null, "kcal"));
        steps.add(step("Active, a day", sum ? terms.active() : null, "kcal"));
        steps.add(step("Weight change along the line through the weigh-ins", Explainer.r2(b.weightChange()), "kg"));
        steps.add(step("Energy in a " + BodyUnit.word(), (double) Math.round(BodyUnit.per(p.bmrKcalPerKg())), "kcal"));
        steps.add(step("Weight change, a day", b.weightChange() == null ? null : terms.change(), "kcal"));
        steps.add(step("These days on their own", terms.resting(), "kcal"));
        if (sum) {
            steps.add(step(
                    "A weigh-in's usual swing (" + pct(p.bmrWeighInSwingPct()) + " of your weight)",
                    b.weighInSwing() == null ? null : StatsApi.round(b.weighInSwing(), 3),
                    "kg"));
            // With nothing else adding to it, this is the days' give or take, which has its own row.
            boolean more = RestingBurnSum.part(b.observedSdDays()) > 0
                    || (RestingBurnSum.part(b.observedSdFast()) > 0 && b.fastChange() != null);
            steps.add(step(
                    "Give or take from the weigh-ins",
                    more ? RestingBurnWords.r(b.observedSdWeighIns()) : null,
                    "kcal"));
            if (RestingBurnSum.part(b.observedSdDays()) > 0) {
                steps.add(step(
                        "A day's usual swing from your average (" + pct(p.bmrDaySwingPct()) + " of your resting burn)",
                        RestingBurnWords.r(EvidenceBmr.daySwing(b.previous(), b.observed(), p)),
                        "kcal"));
                steps.add(step("Give or take from days not logged", RestingBurnWords.r(b.observedSdDays()), "kcal"));
            }
            if (RestingBurnSum.part(b.observedSdFast()) > 0 && b.fastChange() != null) {
                steps.add(step(
                        "The fast change in your weigh-ins",
                        Explainer.r2(b.fastChange().change()),
                        "kg"));
                steps.add(step(
                        "The most body fat changes in that time (" + pct(p.bmrFastestChangePct())
                                + " of your weight a week)",
                        Explainer.r2(b.fastChange().fastest()),
                        "kg"));
                steps.add(step("Give or take from a fast change", RestingBurnWords.r(b.observedSdFast()), "kcal"));
            }
            steps.add(step("Give or take, these days on their own", RestingBurnWords.r(b.observedSd()), "kcal"));
        }
        startingWeight(prior).ifPresent(steps::add);
        steps.add(step(startLabel(prior), prior == null ? null : RestingBurnWords.r(prior.kcal()), "kcal"));
        if (sum && b.previous() != null && b.estimate() != null) {
            steps.add(step("Resting burn " + told.before(), RestingBurnWords.r(b.previous()), "kcal"));
            steps.add(step(
                    "Its give or take, before " + told.day(),
                    RestingBurnWords.r(RestingBurnSum.previousSd(b)),
                    "kcal"));
            steps.add(step("Of these days, not counted before", (double) b.freshDays(), "days"));
            steps.add(step(
                    "How far it moved towards these days",
                    StatsApi.round(b.lambda() * 100, b.lambda() < 0.001 ? 3 : 1),
                    "%"));
        }
        steps.add(step("Resting burn", RestingBurnWords.r(b.estimate()), "kcal"));
        steps.add(step(
                "Its give or take, before rounding to the nearest 10",
                RestingBurnWords.flag(b) == null ? RestingBurnWords.r(b.estimateSd()) : null,
                "kcal"));
        return steps.stream().filter(step -> step.value() != null).toList();
    }

    private static Step step(String label, Double value, String unit) {
        return new Step("", label, value, "days".equals(unit) && value != null && value == 1 ? "day" : unit);
    }

    /** A percentage setting as the working names it: 0.5%, 25%. */
    private static String pct(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString() + "%";
    }

    /**
     * The weight a starting figure worked out from a profile takes, said with where it's from: the
     * latest weigh-ins, never the weight trend while there are weigh-ins to read (§5.3).
     */
    private static Optional<Step> startingWeight(Prior prior) {
        if (prior == null || prior.weight() == null) {
            return Optional.empty();
        }
        Prior.Weight weight = prior.weight();
        String from;
        if (!weight.fromWeighIns()) {
            from = "from your weight trend";
        } else if (weight.from().equals(weight.to())) {
            from = "your weigh-in on " + Fmt.dayLong(weight.from());
        } else {
            from = "the middle of your weigh-ins from " + Fmt.range(weight.from(), weight.to());
        }
        return Optional.of(step("Your weight, " + from, StatsApi.round(weight.kg(), 1), "kg"));
    }

    /** The starting figure in the table of numbers, named as the top of the sheet names it. */
    private static String startLabel(Prior prior) {
        if (prior == null) {
            return "Starting figure";
        }
        return prior.source() == Prior.Source.START_KCAL
                ? "The starting figure you set"
                : "The usual figure for your height, weight, age and sex";
    }
}
