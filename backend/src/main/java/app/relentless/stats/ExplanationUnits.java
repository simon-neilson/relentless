package app.relentless.stats;

import app.relentless.stats.ExplainApi.BmrLineSegment;
import app.relentless.stats.ExplainApi.BmrWeighIn;
import app.relentless.stats.ExplainApi.BmrWorking;
import app.relentless.stats.ExplainApi.BreakdownPart;
import app.relentless.stats.ExplainApi.Explanation;
import app.relentless.stats.ExplainApi.FigurePicture;
import app.relentless.stats.ExplainApi.HistoryDay;
import app.relentless.stats.ExplainApi.InputDay;
import app.relentless.stats.ExplainApi.Step;
import app.relentless.stats.ExplainApi.Term;
import java.util.List;

/**
 * A figure's working with its weights in the body-weight unit (SPEC FR-MEAS-02, D63), as the
 * person reads it. The working is worked out in kg; this converts the figures it gives in kg, and
 * relabels them, once it's done. The sentences are written in the unit as they're made ({@link
 * BodyUnit}). In kg, it's the working as it is.
 */
final class ExplanationUnits {

    private ExplanationUnits() {}

    static Explanation in(Explanation e) {
        if (!BodyUnit.pounds()) {
            return e;
        }
        String unit = e.unit();
        // A trend's readings are in the metric's own unit; everywhere else, the weigh-ins and the
        // weight trend beside a day are weights.
        boolean ownReadings = e.figure() != null && e.figure().endsWith(".trend");
        boolean weights = "kg".equals(unit) || !ownReadings;
        return new Explanation(
                e.figure(),
                e.label(),
                e.date(),
                value(e.value(), unit),
                BodyUnit.label(unit),
                e.formula(),
                e.worked(),
                e.steps() == null
                        ? null
                        : e.steps().stream().map(ExplanationUnits::step).toList(),
                e.window(),
                e.coverage(),
                e.provenanceMix(),
                e.daysUsed(),
                e.inputs() == null
                        ? null
                        : e.inputs().stream()
                                .map(d -> input(d, "kg".equals(unit), weights))
                                .toList(),
                e.settings(),
                e.summary(),
                e.notes(),
                e.paramsHash(),
                e.parts().stream().map(ExplanationUnits::part).toList(),
                e.bmr() == null ? null : bmr(e.bmr()),
                e.picture() == null ? null : picture(e.picture(), unit));
    }

    /** A figure given in {@code unit}, as shown: to two places from kg, whole per lb. */
    private static Double value(Double value, String unit) {
        Double shown = BodyUnit.value(value, unit);
        if (shown == null || shown.equals(value)) {
            return shown;
        }
        if ("kcal/kg".equals(unit)) {
            return (double) Math.round(shown);
        }
        return Explainer.r2(shown);
    }

    private static Double kg(Double kg) {
        return value(kg, "kg");
    }

    private static Step step(Step s) {
        return new Step(s.symbol(), s.label(), value(s.value(), s.unit()), BodyUnit.label(s.unit()));
    }

    private static InputDay input(InputDay d, boolean valueInKg, boolean weights) {
        return new InputDay(
                d.date(),
                d.status(),
                valueInKg ? kg(d.value()) : d.value(),
                d.intake(),
                d.active(),
                weights ? kg(d.weighIn()) : d.weighIn(),
                weights ? kg(d.trend()) : d.trend(),
                d.weight(),
                d.counted(),
                d.source());
    }

    private static BreakdownPart part(BreakdownPart p) {
        return new BreakdownPart(
                p.label(), p.detail(), value(p.value(), p.unit()), BodyUnit.label(p.unit()), p.level(), p.counted());
    }

    private static FigurePicture picture(FigurePicture p, String unit) {
        return new FigurePicture(
                p.terms() == null
                        ? null
                        : p.terms().stream().map(ExplanationUnits::term).toList(),
                p.result() == null ? null : term(p.result()),
                p.untrusted(),
                p.history() == null
                        ? null
                        : p.history().stream()
                                .map(h -> new HistoryDay(h.date(), value(h.value(), unit), h.logged(), h.flagged()))
                                .toList(),
                p.daysLogged());
    }

    private static Term term(Term t) {
        return new Term(t.label(), value(t.value(), t.unit()), BodyUnit.label(t.unit()), t.role(), t.op());
    }

    private static List<BmrWeighIn> weighIns(List<BmrWeighIn> weighIns) {
        return weighIns == null
                ? null
                : weighIns.stream().map(ExplanationUnits::weighIn).toList();
    }

    private static BmrWeighIn weighIn(BmrWeighIn w) {
        return w == null ? null : new BmrWeighIn(w.date(), kg(w.kg()));
    }

    /** Resting burn's weights: the weigh-ins, the line through them and the change along it. */
    private static BmrWorking bmr(BmrWorking b) {
        return new BmrWorking(
                b.method(),
                b.about(),
                b.confidence(),
                b.confidenceLabel(),
                b.lastChecked(),
                b.plusMinus(),
                b.flag(),
                b.why(),
                b.next(),
                b.notes(),
                b.dayNotes(),
                b.giveOrTakeNote(),
                b.equation(),
                b.weighInsNote(),
                b.scale(),
                b.movedNote(),
                b.historyTitle(),
                b.historyNote(),
                b.periodFrom(),
                b.periodTo(),
                b.periodDays(),
                b.daysLogged(),
                b.days(),
                b.daysTitle(),
                b.fromWeighIns(),
                weighIns(b.weighIns()),
                weighIns(b.weighInsLeftOut()),
                weighIns(b.weighInsApart()),
                b.segments() == null
                        ? null
                        : b.segments().stream()
                                .map(s -> new BmrLineSegment(s.from(), s.to(), kg(s.start()), kg(s.end())))
                                .toList(),
                weighIn(b.weighInToCheck()),
                kg(b.weightStart()),
                kg(b.weightEnd()),
                kg(b.weightChange()),
                b.kcalPerKg(),
                b.held(),
                b.gap(),
                b.prior(),
                b.priorFromProfile(),
                b.bandLow(),
                b.bandHigh(),
                b.trendOff(),
                b.history(),
                b.lookBack());
    }
}
