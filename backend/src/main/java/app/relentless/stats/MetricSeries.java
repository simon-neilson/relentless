package app.relentless.stats;

import app.relentless.engine.ProvenanceMix;
import app.relentless.stats.source.DailyValue;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * A metric's daily values over a window, with what's needed for coverage.
 *
 * @param available false when nothing supplies this metric yet (another milestone's data)
 * @param values one per date that has a value, in date order; open days are marked partial
 * @param dayWeights what each day counts for in coverage, between 0 and 1
 */
public record MetricSeries(
        String metric,
        String label,
        String unit,
        boolean additive,
        boolean available,
        List<DailyValue> values,
        Map<LocalDate, Double> dayWeights) {

    /** The values that count towards a figure: complete days only. */
    public List<DailyValue> complete() {
        return values.stream().filter(v -> !v.partial()).toList();
    }

    /** Σ day weights ÷ days elapsed in the window, between 0 and 1 (SPEC §5). */
    public double coverage(ResolvedWindow window, LocalDate today) {
        LocalDate end = window.to().isAfter(today) ? today : window.to();
        if (end.isBefore(window.from())) {
            return 0;
        }
        int days = (int) window.from().until(end, java.time.temporal.ChronoUnit.DAYS) + 1;
        double sum = 0;
        for (Map.Entry<LocalDate, Double> entry : dayWeights.entrySet()) {
            if (!entry.getKey().isBefore(window.from()) && !entry.getKey().isAfter(end)) {
                sum += entry.getValue();
            }
        }
        return Math.min(1, sum / days);
    }

    /** The provenance shares of the complete values. */
    public ProvenanceMix mix() {
        ProvenanceMix total = ProvenanceMix.NONE;
        for (DailyValue value : complete()) {
            total = total.plus(value.mix().shares());
        }
        return total.shares();
    }
}
