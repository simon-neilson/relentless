package app.relentless.stats;

/**
 * How much a figure can be leaned on, from how many readings stand behind it (SPEC §5.5,
 * FR-COACH-13). Data is used from the third reading on, qualified, rather than held back until it's
 * statistically settled: an early read is still a read.
 *
 * @param tier {@code NONE} with no readings; {@code FEW} with one or two, a reading but not yet a
 *     direction or a typical figure; {@code EARLY} from {@link #EARLY_FROM}, usable and said to be
 *     early; {@code FIRM} from {@link #FIRM_FROM}
 * @param readings how many readings, such as weigh-ins or logged days, the figure rests on
 * @param noun what a reading is, such as "weigh-ins" or "logged days"
 * @param note a few words to qualify the figure with, such as "Early read, based on 4 weigh-ins"
 */
public record FigureConfidence(ConfidenceTier tier, int readings, String noun, String note) {

    /** Readings from which a figure is an early read. */
    public static final int EARLY_FROM = 3;

    /** Readings from which a figure is firm. */
    public static final int FIRM_FROM = 7;

    public enum ConfidenceTier {
        NONE,
        FEW,
        EARLY,
        FIRM
    }

    /** The confidence of a figure resting on {@code readings} of what {@code noun} names (plural). */
    public static FigureConfidence of(int readings, String noun) {
        int n = Math.max(0, readings);
        String counted = n + " " + (n == 1 ? singular(noun) : noun);
        if (n == 0) {
            return new FigureConfidence(ConfidenceTier.NONE, 0, noun, "No " + noun + " yet");
        }
        if (n < EARLY_FROM) {
            return new FigureConfidence(
                    ConfidenceTier.FEW, n, noun, "Only " + counted + ": a reading, not yet a direction");
        }
        if (n < FIRM_FROM) {
            return new FigureConfidence(ConfidenceTier.EARLY, n, noun, "Early read, based on " + counted);
        }
        return new FigureConfidence(ConfidenceTier.FIRM, n, noun, "Based on " + counted);
    }

    /** What a reading of the metric is called, plural. */
    public static String noun(String metric) {
        if (metric.equals("weight.trend") || metric.startsWith("measurement.weight")) {
            return "weigh-ins";
        }
        if (metric.startsWith("measurement.") || metric.startsWith("estimate.")) {
            return "measurements";
        }
        if (metric.startsWith("training.") || metric.startsWith("sessions.")) {
            return "days with a session";
        }
        if (metric.startsWith("intake.")
                || metric.startsWith("alcohol.")
                || metric.startsWith("meals.")
                || metric.startsWith("bmr.")
                || metric.equals("energy.balance")
                || metric.equals("energy.balanceSmoothed")) {
            return "logged days";
        }
        return "days";
    }

    private static String singular(String noun) {
        return switch (noun) {
            case "weigh-ins" -> "weigh-in";
            case "measurements" -> "measurement";
            case "days with a session" -> "day with a session";
            case "logged days" -> "logged day";
            default -> noun.endsWith("s") ? noun.substring(0, noun.length() - 1) : noun;
        };
    }
}
