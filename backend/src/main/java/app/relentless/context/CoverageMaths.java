package app.relentless.context;

/**
 * Works out the coverage figure (FR-INT-05).
 *
 * <p>Each item is worth the weight of its importance. By default a useful item weighs nothing: it's
 * optional, so the figure is how much of the core is covered, and 100 is reachable without the
 * useful items. A covered item earns its whole weight, a partly covered one earns a share of it
 * (half by default), and a skipped or not yet covered one earns nothing. An item marked not
 * relevant is left out altogether, so it neither helps nor holds the figure back. The figure is
 * what was earned as a percentage of what could be. The weights and the share are configuration,
 * in {@code context/coverage-templates.yml}.
 */
final class CoverageMaths {

    private final int coreWeight;
    private final int usefulWeight;
    private final double partialCredit;

    CoverageMaths(int coreWeight, int usefulWeight, double partialCredit) {
        this.coreWeight = coreWeight;
        this.usefulWeight = usefulWeight;
        this.partialCredit = partialCredit;
    }

    /** What one item adds to the figure. */
    Tally tally(Importance importance, CoverageStatus status) {
        int weight = importance == Importance.CORE ? coreWeight : usefulWeight;
        return switch (status) {
            case COVERED -> new Tally(weight, weight);
            case PARTIAL -> new Tally(weight * partialCredit, weight);
            case SKIPPED, NOT_COVERED -> new Tally(0, weight);
            case NOT_RELEVANT -> Tally.NONE;
        };
    }

    /** What some items have earned, out of what they could. */
    record Tally(double earned, double possible) {

        static final Tally NONE = new Tally(0, 0);

        Tally plus(Tally other) {
            return new Tally(earned + other.earned, possible + other.possible);
        }

        /**
         * A whole percentage, rounded down so that 100 always means nothing is missing. Null when no
         * item counts: an empty checklist, or one where everything is marked not relevant.
         */
        Integer percent() {
            if (possible <= 0) {
                return null;
            }
            // The small nudge stops a figure such as 57.99999 (which is 58) rounding down to 57.
            return (int) Math.floor(100.0 * earned / possible + 1e-9);
        }
    }
}
