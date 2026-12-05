package app.relentless.engine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One full set of engine parameters (Appendix B), as one calculation used them. The values always
 * come from settings, whose defaults live in {@code settings/defaults.yml} (P1): this class holds no
 * defaults of its own, and {@link #from} fails if a key is missing.
 *
 * @param trendRestartGapDays the trend starts again from the first reading after more than this many
 *     days without one; 0 is off (SPEC §5.2)
 * @param trendRestartReadings the trend starts again from this many readings in a row that all sat
 *     well away from it on one side; 0 is off
 * @param trendRestartPct how far away, as a percentage of the trend, counts as well away
 * @param bmrStartKcal the starting BMR estimate, or null when unset (Mifflin–St Jeor is used)
 * @param bmrHoldToBand hold a sum that's far out before it's counted (SPEC §5.3): {@code evidence}
 *     holds it within three of its own standard deviations of the figure, {@code windowed} to the
 *     plausible band's edge
 * @param bmrWeighInSwingPct how far a weigh-in swings from day to day with water and food, as a
 *     percentage of weight: what makes a weight change read from few weigh-ins uncertain
 * @param bmrDriftPerWeek how far resting burn itself may drift in a week, kcal: what lets an old
 *     figure loosen so new data can move it
 * @param bmrStartSpreadPct how far off the starting figure may be, as a percentage of it
 * @param bmrDaySwingPct how far one day's eating, less its activity, sits from the usual, as a
 *     percentage of the resting burn: what makes a sum read from few logged days uncertain
 * @param bmrFastestChangePct about the fastest a body's weight really changes, as a percentage of
 *     it a week: a change faster than this is part water, which a sum would read as resting burn
 */
public record EngineParams(
        int dayCutoffHour,
        String trendMethod,
        double trendWeightAlpha,
        int trendWindowDays,
        int trendRestartGapDays,
        int trendRestartReadings,
        double trendRestartPct,
        String bmrMethod,
        int bmrWindowDays,
        int bmrKcalPerKg,
        double bmrMinCoverage,
        double bmrWeightEstimated,
        double bmrWeightReconstructed,
        double bmrSmoothingBeta,
        Integer bmrStartKcal,
        double bmrPriorFactor,
        double bmrBandLow,
        double bmrBandHigh,
        boolean bmrHoldToBand,
        double bmrWeighInSwingPct,
        double bmrDriftPerWeek,
        double bmrStartSpreadPct,
        double bmrDaySwingPct,
        double bmrFastestChangePct,
        int energySmoothingDays,
        ActiveKcalSource activeKcalSource,
        double kcalPerStepPerKg,
        double kcalPerKmPerKg) {

    /** The settings that make up a parameter set, in the order they're shown and hashed. */
    public static final List<String> KEYS = List.of(
            "day.cutoffHour",
            "trend.method",
            "trend.weightAlpha",
            "trend.windowDays",
            "trend.restartGapDays",
            "trend.restartReadings",
            "trend.restartPct",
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
            "bmr.holdToBand",
            "bmr.weighInSwingPct",
            "bmr.driftPerWeek",
            "bmr.startSpreadPct",
            "bmr.daySwingPct",
            "bmr.fastestChangePct",
            "energy.smoothingDays",
            "activity.activeKcalSource",
            "activity.kcalPerStepPerKg",
            "activity.kcalPerKmPerKg");

    public EngineParams {
        if (trendWindowDays < 1 || bmrWindowDays < 1 || energySmoothingDays < 1) {
            throw new IllegalArgumentException("Windows must be at least one day");
        }
        if (bmrBandLow > bmrBandHigh) {
            throw new IllegalArgumentException("bmr.bandLow can't be above bmr.bandHigh");
        }
        if (trendRestartGapDays < 0 || trendRestartReadings < 0 || trendRestartPct < 0) {
            throw new IllegalArgumentException("The trend's restart settings can't be negative");
        }
        if (bmrWeighInSwingPct <= 0 || bmrDriftPerWeek < 0 || bmrStartSpreadPct <= 0 || bmrDaySwingPct < 0) {
            throw new IllegalArgumentException(
                    "bmr.weighInSwingPct and bmr.startSpreadPct must be above zero, and bmr.driftPerWeek and"
                            + " bmr.daySwingPct can't be negative");
        }
        if (bmrFastestChangePct <= 0) {
            throw new IllegalArgumentException("bmr.fastestChangePct must be above zero");
        }
    }

    /**
     * Builds a parameter set from setting values keyed as in {@link #KEYS}: numbers, strings, or null
     * for an unset {@code bmr.startKcal}.
     */
    public static EngineParams from(Map<String, ?> values) {
        for (String key : KEYS) {
            if (!values.containsKey(key)) {
                throw new IllegalArgumentException("Missing engine setting " + key);
            }
        }
        Object start = values.get("bmr.startKcal");
        return new EngineParams(
                integer(values, "day.cutoffHour"),
                text(values, "trend.method"),
                number(values, "trend.weightAlpha"),
                integer(values, "trend.windowDays"),
                integer(values, "trend.restartGapDays"),
                integer(values, "trend.restartReadings"),
                number(values, "trend.restartPct"),
                text(values, "bmr.method"),
                integer(values, "bmr.windowDays"),
                integer(values, "bmr.kcalPerKg"),
                number(values, "bmr.minCoverage"),
                number(values, "bmr.weightEstimated"),
                number(values, "bmr.weightReconstructed"),
                number(values, "bmr.smoothingBeta"),
                start == null ? null : ((Number) start).intValue(),
                number(values, "bmr.priorFactor"),
                number(values, "bmr.bandLow"),
                number(values, "bmr.bandHigh"),
                bool(values, "bmr.holdToBand"),
                number(values, "bmr.weighInSwingPct"),
                number(values, "bmr.driftPerWeek"),
                number(values, "bmr.startSpreadPct"),
                number(values, "bmr.daySwingPct"),
                number(values, "bmr.fastestChangePct"),
                integer(values, "energy.smoothingDays"),
                ActiveKcalSource.fromSetting(text(values, "activity.activeKcalSource")),
                number(values, "activity.kcalPerStepPerKg"),
                number(values, "activity.kcalPerKmPerKg"));
    }

    /** The parameters as setting values, keyed and ordered as in {@link #KEYS}. */
    public Map<String, Object> asSettings() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("day.cutoffHour", dayCutoffHour);
        map.put("trend.method", trendMethod);
        map.put("trend.weightAlpha", trendWeightAlpha);
        map.put("trend.windowDays", trendWindowDays);
        map.put("trend.restartGapDays", trendRestartGapDays);
        map.put("trend.restartReadings", trendRestartReadings);
        map.put("trend.restartPct", trendRestartPct);
        map.put("bmr.method", bmrMethod);
        map.put("bmr.windowDays", bmrWindowDays);
        map.put("bmr.kcalPerKg", bmrKcalPerKg);
        map.put("bmr.minCoverage", bmrMinCoverage);
        map.put("bmr.weightEstimated", bmrWeightEstimated);
        map.put("bmr.weightReconstructed", bmrWeightReconstructed);
        map.put("bmr.smoothingBeta", bmrSmoothingBeta);
        map.put("bmr.startKcal", bmrStartKcal);
        map.put("bmr.priorFactor", bmrPriorFactor);
        map.put("bmr.bandLow", bmrBandLow);
        map.put("bmr.bandHigh", bmrBandHigh);
        map.put("bmr.holdToBand", bmrHoldToBand);
        map.put("bmr.weighInSwingPct", bmrWeighInSwingPct);
        map.put("bmr.driftPerWeek", bmrDriftPerWeek);
        map.put("bmr.startSpreadPct", bmrStartSpreadPct);
        map.put("bmr.daySwingPct", bmrDaySwingPct);
        map.put("bmr.fastestChangePct", bmrFastestChangePct);
        map.put("energy.smoothingDays", energySmoothingDays);
        map.put("activity.activeKcalSource", activeKcalSource.setting());
        map.put("activity.kcalPerStepPerKg", kcalPerStepPerKg);
        map.put("activity.kcalPerKmPerKg", kcalPerKmPerKg);
        return Collections.unmodifiableMap(map);
    }

    /** A copy with some settings changed, for previews (FR-ENG-02). */
    public EngineParams with(Map<String, ?> changes) {
        Map<String, Object> merged = new LinkedHashMap<>(asSettings());
        changes.forEach((key, value) -> {
            if (!KEYS.contains(key)) {
                throw new IllegalArgumentException("Not an engine setting: " + key);
            }
            merged.put(key, value);
        });
        return from(merged);
    }

    private static int integer(Map<String, ?> values, String key) {
        return ((Number) required(values, key)).intValue();
    }

    private static double number(Map<String, ?> values, String key) {
        return ((Number) required(values, key)).doubleValue();
    }

    private static boolean bool(Map<String, ?> values, String key) {
        Object value = required(values, key);
        return value instanceof Boolean b ? b : Boolean.parseBoolean(value.toString());
    }

    private static String text(Map<String, ?> values, String key) {
        return required(values, key).toString();
    }

    private static Object required(Map<String, ?> values, String key) {
        Object value = values.get(key);
        if (value == null) {
            throw new IllegalArgumentException("Engine setting " + key + " can't be empty");
        }
        return value;
    }
}
