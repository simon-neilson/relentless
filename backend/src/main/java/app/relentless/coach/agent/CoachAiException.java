package app.relentless.coach.agent;

import app.relentless.ai.PersonalAiException;
import org.jspecify.annotations.Nullable;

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
    private final @Nullable String forPerson;

    public CoachAiException(Failure failure, String message) {
        super(message);
        this.failure = failure;
        this.forPerson = null;
    }

    public CoachAiException(Failure failure, String message, Throwable cause) {
        super(message, cause);
        this.failure = failure;
        this.forPerson = null;
    }

    /**
     * A failure of the person's own AI (SPEC FR-OWN-05), with its provider named in {@code forPerson}.
     */
    public static CoachAiException ownAi(PersonalAiException cause) {
        return new CoachAiException(Failure.UNAVAILABLE, cause.getMessage(), cause);
    }

    private CoachAiException(Failure failure, String forPerson, PersonalAiException cause) {
        super("The person's own AI failed", cause);
        this.failure = failure;
        this.forPerson = forPerson;
    }

    public Failure failure() {
        return failure;
    }

    /** Words for the person that name what failed, when the general ones for the failure won't do. */
    public @Nullable String forPerson() {
        return forPerson;
    }
}
