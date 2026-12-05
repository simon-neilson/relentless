package app.relentless.stats;

import app.relentless.engine.Provenance;
import app.relentless.engine.ProvenanceMix;
import app.relentless.stats.ExplainApi.BreakdownPart;
import app.relentless.stats.ExplainApi.Explanation;
import app.relentless.stats.ExplainApi.Step;
import app.relentless.stats.StatsApi.Mix;
import app.relentless.stats.StatsApi.WindowView;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Says an estimate's working in words (FR-MEAS-06): the equation with the day's numbers, each
 * input with the day it was measured, the likely range, and where the equation comes from. The
 * figures come worked out from {@link Estimates} as a {@link Estimates.Point}; this only presents
 * them.
 */
final class EstimateExplanation {

    private EstimateExplanation() {}

    static Explanation of(Snapshot snapshot, EstimateCatalog.Equation equation, LocalDate day) {
        Estimates.Point point = Metrics.estimatePoints(equation, snapshot).stream()
                .filter(p -> !p.date().isAfter(day))
                .reduce((a, b) -> b)
                .orElse(null);
        return point == null ? none(snapshot, equation, day) : of(snapshot, equation, point);
    }

    /** No estimate yet: what it needs measured. */
    private static Explanation none(Snapshot snapshot, EstimateCatalog.Equation equation, LocalDate day) {
        List<String> needed = equation.measurementInputs().stream()
                .map(EstimateService::label)
                .map(l -> l.toLowerCase(Locale.ROOT))
                .toList();
        return new Explanation(
                equation.metric(),
                label(equation),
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
                sourceNotes(equation),
                EngineSettings.hash(snapshot.params()));
    }

    private static Explanation of(Snapshot snapshot, EstimateCatalog.Equation equation, Estimates.Point point) {
        Working working = equation.form() == EstimateCatalog.Form.RATIO
                ? ratio(point, equation.decimals())
                : linear(point, equation, label(equation));
        return new Explanation(
                equation.metric(),
                label(equation),
                point.date(),
                Explainer.r(point.value()),
                equation.unit(),
                working.formula(),
                working.worked(),
                working.steps(),
                new WindowView("range:" + point.date() + ".." + point.date(), point.date(), point.date(), 1),
                1,
                Mix.of(ProvenanceMix.of(Provenance.ESTIMATED, 1)),
                1,
                List.of(),
                List.of(),
                equation.about().strip(),
                notes(equation, point),
                EngineSettings.hash(snapshot.params()),
                working.parts());
    }

    private static String label(EstimateCatalog.Equation equation) {
        return equation.label() + " (estimated)";
    }

    /** The equation in words, with the day's numbers in it, its inputs, and each term's share. */
    private record Working(String formula, String worked, List<Step> steps, List<BreakdownPart> parts) {}

    /** A ratio: top ÷ bottom. */
    private static Working ratio(Estimates.Point point, int places) {
        Estimates.Term top = point.terms().get(0);
        Estimates.Term bottom = point.terms().get(1);
        String formula = EstimateService.label(top.input()) + " ÷ " + EstimateService.label(bottom.input());
        String worked = Fmt.number(top.value(), 1) + " ÷ " + Fmt.number(bottom.value(), 1) + " = "
                + Fmt.number(point.value(), places);
        List<Step> steps = new ArrayList<>();
        for (Estimates.Term t : point.terms()) {
            steps.add(new Step(
                    EstimateService.label(t.input()), measured(t), t.value(), EstimateService.unit(t.input())));
        }
        return new Working(formula, worked, steps, new ArrayList<>());
    }

    /** A sum of terms, each a coefficient times an input, and a constant. */
    private static Working linear(Estimates.Point point, EstimateCatalog.Equation equation, String label) {
        String unit = equation.unit();
        List<Step> steps = new ArrayList<>();
        List<BreakdownPart> parts = new ArrayList<>();
        StringBuilder formula = new StringBuilder();
        StringBuilder worked = new StringBuilder();
        boolean first = true;
        for (Estimates.Term t : point.terms()) {
            String name = EstimateService.label(t.input()).toLowerCase(Locale.ROOT);
            String coefficient = coefficient(t.coefficient());
            String sign = t.coefficient() < 0 ? "− " : first ? "" : "+ ";
            String lead = (first ? "" : " ") + sign + coefficient + " × ";
            formula.append(lead).append(name);
            worked.append(lead).append(Fmt.number(t.value(), 1));
            steps.add(new Step(
                    EstimateService.label(t.input()),
                    measured(t),
                    Explainer.r(t.value()),
                    EstimateService.unit(t.input())));
            parts.add(new BreakdownPart(
                    (t.coefficient() < 0 ? "− " : "") + coefficient + " × " + name,
                    Fmt.number(t.value(), 1) + " " + EstimateService.unit(t.input())
                            + (t.measuredOn() == null ? "" : " on " + Fmt.date(t.measuredOn())),
                    Explainer.r(t.contribution()),
                    unit,
                    1,
                    null));
            first = false;
        }
        String constant = coefficient(point.constant());
        String sign = point.constant() < 0 ? "− " : "+ ";
        formula.append(" ").append(sign).append(constant);
        worked.append(" ")
                .append(sign)
                .append(constant)
                .append(" = ")
                .append(Fmt.number(point.value(), equation.decimals()));
        parts.add(new BreakdownPart("Constant", null, Explainer.r(point.constant()), unit, 1, null));
        parts.addFirst(new BreakdownPart(label, Fmt.date(point.date()), Explainer.r(point.value()), unit, 0, null));
        return new Working(formula.toString(), worked.toString(), steps, parts);
    }

    /** The likely range, any cautions, what can mislead it, and where the equation comes from. */
    private static List<String> notes(EstimateCatalog.Equation equation, Estimates.Point point) {
        int places = equation.decimals();
        List<String> notes = new ArrayList<>();
        if (point.low() != null && point.high() != null) {
            notes.add("Likely between " + Fmt.number(point.low(), places) + " and " + Fmt.number(point.high(), places)
                    + " " + equation.unit() + "."
                    + (equation.errorNote() == null
                            ? ""
                            : " " + equation.errorNote().strip()));
        }
        for (Estimates.Caution caution : point.cautions()) {
            notes.add(caution(caution));
        }
        if (equation.lowersWithMuscle() != null) {
            notes.add(
                    "Your " + EstimateService.label(equation.lowersWithMuscle()).toLowerCase(Locale.ROOT)
                            + " stands in for fat under the skin, so muscle gained there lowers the estimate with no change"
                            + " in visceral fat.");
        }
        notes.addAll(sourceNotes(equation));
        notes.add("It's an estimate from tape measurements, not a scan, and it's never saved as a measurement.");
        return notes;
    }

    private static String caution(Estimates.Caution caution) {
        return switch (caution) {
            case OUTSIDE_AGES -> "You're older than the people the equation was made for, so it may be less accurate.";
            case OUTSIDE_BMIS -> "Your BMI is outside the range the equation was made for, so it may be less accurate.";
            case BELOW_ZERO -> "The equation gave less than zero, which means very little; it's shown as zero.";
        };
    }

    /** Where the equation comes from, and who it was made for. */
    private static List<String> sourceNotes(EstimateCatalog.Equation equation) {
        List<String> notes = new ArrayList<>();
        notes.add("From " + equation.source()
                + (equation.sourceNote() == null
                        ? "."
                        : ". " + equation.sourceNote().strip()));
        if (equation.population() != null) {
            notes.add(equation.population().strip());
        }
        return notes;
    }

    /** A coefficient as the source gives it, without its sign: 6, 4.41, 92.713. */
    private static String coefficient(double value) {
        return BigDecimal.valueOf(Math.abs(value)).stripTrailingZeros().toPlainString();
    }

    private static String measured(Estimates.Term t) {
        return t.measuredOn() == null ? "From your profile" : "Measured on " + Fmt.date(t.measuredOn());
    }
}
