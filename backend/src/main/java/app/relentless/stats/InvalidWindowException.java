package app.relentless.stats;

/** A window, metric or aggregation the stats service can't read. Shown to the caller as a 400. */
public class InvalidWindowException extends RuntimeException {

    public InvalidWindowException(String message) {
        super(message);
    }
}
