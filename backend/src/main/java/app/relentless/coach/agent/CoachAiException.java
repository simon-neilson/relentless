package app.relentless.coach.agent;

/** A coaching run that couldn't finish. Nothing half-written is kept (SPEC §6.6). */
public class CoachAiException extends RuntimeException {

    /** Why it stopped, as the app shows it. */
    public enum Failure {
        /** Claude declined, even after the server-side fallback. */
        REFUSED,
        /** The task's time ran out. */
        TIMEOUT,
        /** The answer hit the output limit before it was finished. */
        TRUNCATED,
        /** More tool rounds than the task allows. */
        TOO_MANY_STEPS,
        /** Claude couldn't be reached or answered with an error. */
        UNAVAILABLE
    }

    private final Failure failure;

    public CoachAiException(Failure failure, String message) {
        super(message);
        this.failure = failure;
    }

    public CoachAiException(Failure failure, String message, Throwable cause) {
        super(message, cause);
        this.failure = failure;
    }

    public Failure failure() {
        return failure;
    }
}
