package app.relentless.stats.source;

/**
 * What a metric is.
 *
 * @param unit such as {@code kcal}, {@code g}, {@code kg} or {@code steps}
 * @param additive whether summing days makes sense (intake, steps), as opposed to levels (weight)
 */
public record MetricInfo(String label, String unit, boolean additive) {}
