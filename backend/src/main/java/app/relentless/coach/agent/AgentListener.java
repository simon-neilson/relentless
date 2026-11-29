package app.relentless.coach.agent;

/** Hears a coaching run as it happens, to stream it to the app (NFR-UX-02). */
public interface AgentListener {

    /** What the run is doing now. */
    enum Phase {
        /** Claude is thinking or writing. */
        THINKING,
        /** Fetching figures with tools. */
        CHECKING_DATA,
        /** Rewriting after a check found a problem. */
        REVISING
    }

    AgentListener NONE = new AgentListener() {};

    default void onPhase(Phase phase) {}

    /** A piece of answer text. */
    default void onText(String delta) {}

    /** Throw away the text so far: it was a step on the way, not the answer. */
    default void onReset() {}
}
