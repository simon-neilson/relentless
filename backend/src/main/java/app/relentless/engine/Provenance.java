package app.relentless.engine;

/**
 * How an entry's numbers were obtained (SPEC §3). The engine weighs data by it: precise data counts
 * fully, and the other two count by {@code bmr.weightEstimated} and {@code bmr.weightReconstructed}.
 */
public enum Provenance {
    /** Weighed, read from a label, measured, or imported from a device. */
    PRECISE,
    /** From a description or a photo. */
    ESTIMATED,
    /** Back-filled from general recall. */
    RECONSTRUCTED;

    /** The weight this provenance carries in coverage and weighted means (SPEC §5.3). */
    public double weight(EngineParams params) {
        return switch (this) {
            case PRECISE -> 1.0;
            case ESTIMATED -> params.bmrWeightEstimated();
            case RECONSTRUCTED -> params.bmrWeightReconstructed();
        };
    }
}
