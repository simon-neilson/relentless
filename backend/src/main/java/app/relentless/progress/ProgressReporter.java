package app.relentless.progress;

/**
 * Where a long request reports how far it has got (NFR-UX-11). Reporting costs next to nothing
 * and never fails the request; {@link #NONE} ignores it, for callers that aren't followed.
 */
public interface ProgressReporter {

    /** Ignores everything: for requests nobody is following. */
    ProgressReporter NONE = new ProgressReporter() {
        @Override
        public void stage(ProgressStage stage, int total) {}

        @Override
        public void advance(int done, String detail) {}
    };

    /** Starts the next step: {@code total} things to do, or 0 when they can't be counted. */
    void stage(ProgressStage stage, int total);

    /** {@code done} of this step's things are done, and what's being worked on, if worth saying. */
    void advance(int done, String detail);

    default void advance(int done) {
        advance(done, null);
    }
}
