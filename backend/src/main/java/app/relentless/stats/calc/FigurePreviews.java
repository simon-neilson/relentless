package app.relentless.stats.calc;

import app.relentless.engine.DayResult;
import app.relentless.stats.Explainer;
import app.relentless.stats.InvalidWindowException;
import app.relentless.stats.MetricSeries;
import app.relentless.stats.Metrics;
import app.relentless.stats.ResolvedWindow;
import app.relentless.stats.Snapshot;
import app.relentless.stats.StatsApi;
import app.relentless.stats.WorkingUnits;
import app.relentless.stats.calc.CalcProfileApi.FigurePreview;
import app.relentless.stats.calc.CalcProfileApi.FigurePreviewDay;
import app.relentless.stats.calc.CalcProfileApi.PreviewMove;
import app.relentless.stats.source.DailyValue;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import org.springframework.stereotype.Component;

/**
 * A Show the working figure worked out with the settings in effect and with changes, for the
 * settings preview (FR-ENG-02): the day's figure and its working both ways, the figure on every day
 * of the window, and what the change moves over it.
 */
@Component
public class FigurePreviews {

    private final Explainer explainer;
    private final Metrics metrics;

    FigurePreviews(Explainer explainer, Metrics metrics) {
        this.explainer = explainer;
        this.metrics = metrics;
    }

    FigurePreview preview(
            UUID userId,
            String figure,
            LocalDate date,
            Snapshot current,
            Snapshot proposed,
            ResolvedWindow window,
            StatsApi.ChartResponse currentChart,
            StatsApi.ChartResponse proposedChart) {
        if (figure.equals("aggregate") || !(Explainer.FIGURES.contains(figure) || Metrics.isTrend(figure))) {
            throw new InvalidWindowException("Can't preview " + figure + "; use one of " + Explainer.FIGURES);
        }
        LocalDate day = date == null ? current.today() : date;
        String metric = metric(figure);
        MetricSeries before = metrics.series(metric, current, window.from(), window.to());
        MetricSeries after = metrics.series(metric, proposed, window.from(), window.to());
        Map<LocalDate, Double> nowByDay = byDay(before);
        Map<LocalDate, Double> newByDay = byDay(after);
        boolean bmr = figure.startsWith("bmr.");

        // A weight in the body-weight unit (FR-MEAS-02), as the working says it.
        String unit = WorkingUnits.shownUnit(before.unit());
        java.util.function.UnaryOperator<Double> shown = v -> WorkingUnits.shown(v, before.unit());
        List<FigurePreviewDay> days = new ArrayList<>();
        for (LocalDate d = window.from(); !d.isAfter(window.to()); d = d.plusDays(1)) {
            Double now = nowByDay.get(d);
            Double next = newByDay.get(d);
            if (now == null && next == null) {
                continue;
            }
            days.add(new FigurePreviewDay(
                    d,
                    shown.apply(round(now)),
                    shown.apply(round(next)),
                    bmr && flagged(current, d),
                    bmr && flagged(proposed, d)));
        }

        List<PreviewMove> moves = new ArrayList<>();
        moves.add(new PreviewMove(
                "average", unit, shown.apply(round(average(before))), shown.apply(round(average(after)))));
        moves.add(new PreviewMove("swing", unit, shown.apply(round(swing(before))), shown.apply(round(swing(after)))));
        if (bmr) {
            moves.add(new PreviewMove(
                    "flagged",
                    "days",
                    (double) days.stream().filter(FigurePreviewDay::flaggedNow).count(),
                    (double) days.stream()
                            .filter(FigurePreviewDay::flaggedProposed)
                            .count()));
        }
        moves.add(new PreviewMove(
                "balance", "kcal", round(averageBalance(currentChart)), round(averageBalance(proposedChart))));
        Predicate<Double> onBudget = onBudget(currentChart.targets());
        moves.add(new PreviewMove(
                "onBudget",
                "days",
                onBudget == null ? null : daysOnBudget(currentChart, onBudget),
                onBudget == null ? null : daysOnBudget(proposedChart, onBudget)));

        return new FigurePreview(
                figure,
                day,
                before.label(),
                unit,
                shown.apply(round(valueOn(current, metric, day))),
                shown.apply(round(valueOn(proposed, metric, day))),
                WorkingUnits.shown(explainer.explainPreview(userId, current, figure, day)),
                WorkingUnits.shown(explainer.explainPreview(userId, proposed, figure, day)),
                days,
                moves);
    }

    /** The stats metric behind a Show the working figure. */
    public static String metric(String figure) {
        return switch (figure) {
            case "energy.active" -> "activity.activeKcal";
            case "energy.intake" -> "intake.kcal";
            default -> figure;
        };
    }

    private Double valueOn(Snapshot snapshot, String metric, LocalDate day) {
        return metrics.series(metric, snapshot, day, day).values().stream()
                .findFirst()
                .map(DailyValue::value)
                .orElse(null);
    }

    private static Map<LocalDate, Double> byDay(MetricSeries series) {
        Map<LocalDate, Double> out = new HashMap<>();
        for (DailyValue v : series.values()) {
            out.put(v.date(), v.value());
        }
        return out;
    }

    private static boolean flagged(Snapshot snapshot, LocalDate day) {
        DayResult result = snapshot.timeline().on(day);
        return result != null && result.bmr() != null && result.bmr().lowConfidence();
    }

    /** The mean over complete days, or null with none. */
    static Double average(MetricSeries series) {
        return series.complete().stream().mapToDouble(DailyValue::value).average().stream()
                .boxed()
                .findFirst()
                .orElse(null);
    }

    /** The mean size of the change from one complete day to the next, or null under two days. */
    static Double swing(MetricSeries series) {
        List<DailyValue> days = series.complete();
        double total = 0;
        int steps = 0;
        for (int i = 1; i < days.size(); i++) {
            if (days.get(i).date().equals(days.get(i - 1).date().plusDays(1))) {
                total += Math.abs(days.get(i).value() - days.get(i - 1).value());
                steps++;
            }
        }
        return steps == 0 ? null : total / steps;
    }

    private static Double averageBalance(StatsApi.ChartResponse chart) {
        return chart.days().stream()
                .filter(d -> d.logged() && d.balance() != null && d.status() != app.relentless.engine.DayStatus.OPEN)
                .mapToDouble(StatsApi.ChartDay::balance)
                .average()
                .stream()
                .boxed()
                .findFirst()
                .orElse(null);
    }

    /**
     * Whether a day's balance meets the target deficit, from the balance target a deficit becomes
     * (StatsTargets); null with no target deficit.
     */
    static Predicate<Double> onBudget(List<StatsApi.TargetView> targets) {
        for (StatsApi.TargetView t : targets) {
            if (t.metric().equals("energy.balance") && !t.comparator().equals("atLeast")) {
                double value = t.value();
                return balance -> balance <= value;
            }
        }
        return null;
    }

    private static Double daysOnBudget(StatsApi.ChartResponse chart, Predicate<Double> onBudget) {
        return (double) chart.days().stream()
                .filter(d -> d.logged() && d.balance() != null && d.status() != app.relentless.engine.DayStatus.OPEN)
                .filter(d -> onBudget.test(d.balance()))
                .count();
    }

    private static Double round(Double value) {
        return value == null ? null : Math.round(value * 10) / 10.0;
    }
}
