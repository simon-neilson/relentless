package app.relentless.stats.source;

/**
 * A confirmed derived target (SPEC §3), such as a protein minimum or a target deficit, as the Today
 * and Trends screens draw it.
 *
 * @param metric the stats metric it applies to, such as {@code intake.protein} or {@code
 *     energy.balanceSmoothed}
 * @param comparator {@code atLeast}, {@code atMost} or {@code about}
 */
public record Target(String name, String metric, String comparator, double value, String unit) {}
