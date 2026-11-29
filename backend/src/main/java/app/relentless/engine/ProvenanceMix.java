package app.relentless.engine;

/**
 * How much of something came from each provenance: kcal for intake, a count of days or readings
 * elsewhere. The amounts are absolute; {@link #shares()} turns them into proportions.
 */
public record ProvenanceMix(double precise, double estimated, double reconstructed) {

    public static final ProvenanceMix NONE = new ProvenanceMix(0, 0, 0);

    public ProvenanceMix {
        if (precise < 0 || estimated < 0 || reconstructed < 0) {
            throw new IllegalArgumentException("Provenance amounts can't be negative");
        }
    }

    /** All of {@code amount} from one provenance. */
    public static ProvenanceMix of(Provenance provenance, double amount) {
        return switch (provenance) {
            case PRECISE -> new ProvenanceMix(amount, 0, 0);
            case ESTIMATED -> new ProvenanceMix(0, amount, 0);
            case RECONSTRUCTED -> new ProvenanceMix(0, 0, amount);
        };
    }

    public double total() {
        return precise + estimated + reconstructed;
    }

    public boolean isEmpty() {
        return total() <= 0;
    }

    public ProvenanceMix plus(ProvenanceMix other) {
        return new ProvenanceMix(
                precise + other.precise, estimated + other.estimated, reconstructed + other.reconstructed);
    }

    public ProvenanceMix times(double factor) {
        return new ProvenanceMix(precise * factor, estimated * factor, reconstructed * factor);
    }

    /** The proportions, adding up to 1; all zero when the mix is empty. */
    public ProvenanceMix shares() {
        double total = total();
        return total <= 0 ? NONE : times(1 / total);
    }

    /**
     * The average provenance weight of the mix, between 0 and 1: what one day made of this mix
     * counts for. An empty mix has no weight of its own, so the caller decides.
     */
    public double weight(EngineParams params) {
        double total = total();
        if (total <= 0) {
            throw new IllegalStateException("An empty mix has no weight");
        }
        return (precise * Provenance.PRECISE.weight(params)
                        + estimated * Provenance.ESTIMATED.weight(params)
                        + reconstructed * Provenance.RECONSTRUCTED.weight(params))
                / total;
    }
}
