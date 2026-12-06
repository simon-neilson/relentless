package app.relentless.coach.tools;

import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * What kind of data mostly stands behind a cited figure, from its provenance mix (SPEC §3), so the
 * apps can say it in a few words instead of showing percentages.
 */
public enum StatQuality {
    /** Nearly all of it was measured, weighed, read from a label or recorded by a device. */
    MEASURED,
    /** More of it was measured than anything else. */
    MOSTLY_MEASURED,
    /** More of it was estimated from a description or a photo than anything else. */
    MOSTLY_ESTIMATED,
    /** More of it was filled in later from memory than anything else. */
    MOSTLY_FILLED_IN;

    /** The share of precise data at or above which a figure counts as measured. */
    static final double ALL_MEASURED = 0.95;

    /** From shares of {@code precise}, {@code estimated} and {@code reconstructed}; null with no data. */
    static @Nullable StatQuality of(@Nullable Map<String, Double> mix) {
        if (mix == null) {
            return null;
        }
        double precise = share(mix, "precise");
        double estimated = share(mix, "estimated");
        double reconstructed = share(mix, "reconstructed");
        double total = precise + estimated + reconstructed;
        if (total <= 0) {
            return null;
        }
        if (precise / total >= ALL_MEASURED) {
            return MEASURED;
        }
        if (precise >= estimated && precise >= reconstructed) {
            return MOSTLY_MEASURED;
        }
        return estimated >= reconstructed ? MOSTLY_ESTIMATED : MOSTLY_FILLED_IN;
    }

    private static double share(Map<String, Double> mix, String key) {
        Double value = mix.get(key);
        return value == null || value.isNaN() || value < 0 ? 0 : value;
    }
}
