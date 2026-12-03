package app.relentless.ownai;

import app.relentless.ai.PersonalAiException;

/**
 * A person's own AI failed (FR-OWN-05), with the reason kept on the connection. Its message is written for the
 * person and names their provider; it never holds the key, the address or the provider's own
 * message, which can echo what was sent.
 */
public class OwnAiException extends PersonalAiException {

    /** Why it failed, kept with the connection (FR-OWN-05). */
    public enum Reason {
        /** The address the person gave can't be used. */
        BAD_ADDRESS,
        /** The provider refused the key. */
        KEY_REFUSED,
        /** The account has no credit or the model isn't allowed. */
        NOT_ALLOWED,
        /** The model isn't known to the provider. */
        UNKNOWN_MODEL,
        /** Too many requests, after retrying. */
        RATE_LIMITED,
        /** No answer in time. */
        TIMEOUT,
        /** The server couldn't be reached, or failed. */
        UNAVAILABLE,
        /** The provider wouldn't take the request with this model. */
        REJECTED,
        /** The answer was too long, or not in the format expected. */
        BAD_ANSWER,
        /** The request needs something the model can't do, and the person turned those off (FR-OWN-04). */
        CANT_DO
    }

    private final Reason reason;

    public OwnAiException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public OwnAiException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    static OwnAiException badAddress(String message) {
        return new OwnAiException(Reason.BAD_ADDRESS, message);
    }

    public Reason reason() {
        return reason;
    }
}
