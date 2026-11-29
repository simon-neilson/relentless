package app.relentless.training;

/** What a set is for (FR-TRN-12). Warm-ups aren't counted in volume, records or pace. */
public enum SetKind {
    WARMUP,
    WORKING,
    DROP;

    public boolean counts() {
        return this != WARMUP;
    }
}
