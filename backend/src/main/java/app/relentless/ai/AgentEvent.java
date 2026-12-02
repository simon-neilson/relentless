package app.relentless.ai;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * Something the app shows while Claude works on a message: progress, the reply, what was done (with
 * undo), a question with native controls, a confirmation, a screen to open, a hand-off or a prompt
 * to seek care. Sent as Server-Sent Events, the event name being {@link #type} (§6.6, NFR-UX-02).
 *
 * <p>The field for the event's type is set; the others are null. Free-form JSON fields such as
 * {@code detail} and {@code preview} aren't marked nullable in the spec, because the generated
 * client's {@code JsonNode} already holds any value, null included.
 */
public record AgentEvent(
        Type type,
        @Schema(nullable = true) String text,
        @Schema(nullable = true) Applied applied,
        @Schema(nullable = true) Question question,
        @Schema(nullable = true) Navigation navigation,
        @Schema(nullable = true) Handoff handoff,
        @Schema(nullable = true) UUID conversationId,
        @Schema(nullable = true) MedicalAlert alert) {

    @Schema(name = "AgentEventType")
    public enum Type {
        /**
         * Working ("escalated" when moved to a stronger model), or "continued" when the conversation
         * carries on in a new one, whose id is in {@code conversationId}: send later messages there.
         * After "escalated" or "reset", drop any text streamed so far: it wasn't the reply.
         */
        STATUS,
        /**
         * More of the reply as it's written (NFR-UX-02), streamed only; TEXT then carries the reply
         * whole. Never in a JSON result.
         */
        DELTA,
        /** The coach's reply. */
        TEXT,
        /** Something was done, such as entries logged; offer Undo. */
        APPLIED,
        /** A question to answer with native controls (FR-NLI-06). */
        QUESTION,
        /** A preview of a wide-reaching change, which needs a tap to confirm (FR-NLI-06). */
        CONFIRM,
        /** Open a screen (FR-NLI-02). */
        NAVIGATE,
        /** Continue in another task, such as a question for {@code ask} or a back-fill (FR-AI-03). */
        HANDOFF,
        /**
         * What the person wrote mentions a warning sign: a prompt to seek care, to show under what
         * they wrote (FR-COACH-09). It comes before the reply and anything the turn saves.
         */
        ALERT,
        /** The turn failed; nothing half-saved (§6.6). */
        ERROR,
        /** The turn ended; it may be waiting for an answer. */
        DONE
    }

    /**
     * @param kind what was done, such as {@code entries_logged}, {@code entries_changed}, {@code undone}
     * @param summary one line saying what was done, like "Logged 2 flat whites at 9:10 am"
     * @param changesetId undo it with {@code POST /changesets/{id}/undo}; null when there's nothing to undo
     * @param detail what was saved, such as the entries, for confirmation cards
     */
    @Schema(name = "AgentApplied")
    public record Applied(
            String kind,
            String summary,
            @Schema(nullable = true) UUID changesetId,
            JsonNode detail) {}

    /**
     * A structured question (§6.4 ask_user) or a confirmation.
     *
     * @param toolUseId send it back with the answer
     * @param type the control to show: single_choice, multiple_choice, number, range, date,
     *     date_range, yes_no, short_text, long_text, or confirm
     * @param why why it's being asked
     * @param preview for a confirmation, what will change
     */
    @Schema(name = "AgentQuestion")
    public record Question(
            String toolUseId,
            String type,
            String prompt,
            List<Option> options,
            @Schema(nullable = true) String unit,
            @Schema(nullable = true) BigDecimal min,
            @Schema(nullable = true) BigDecimal max,
            boolean allowSkip,
            @Schema(nullable = true) String why,
            JsonNode preview) {}

    @Schema(name = "AgentOption")
    public record Option(String value, String label) {}

    /** @param screen a screen key such as {@code day}, {@code trends} or {@code exercise_history} */
    @Schema(name = "AgentNavigation")
    public record Navigation(String screen, Map<String, String> params) {}

    @Schema(name = "AgentHandoff")
    public record Handoff(String task, String input) {}

    public static AgentEvent status(String text) {
        return new AgentEvent(Type.STATUS, text, null, null, null, null, null, null);
    }

    /** The conversation carries on in a new one; send later messages to its id. */
    public static AgentEvent continued(UUID conversationId) {
        return new AgentEvent(Type.STATUS, "continued", null, null, null, null, conversationId, null);
    }

    /**
     * The message with this client id was already received (sent again after a dropped
     * connection): nothing ran again. Open the conversation to see what came of it.
     */
    public static AgentEvent duplicate() {
        return status(DUPLICATE);
    }

    /** The STATUS text of {@link #duplicate()}. */
    public static final String DUPLICATE = "duplicate";

    /** More of the reply as it's written. */
    public static AgentEvent delta(String text) {
        return new AgentEvent(Type.DELTA, text, null, null, null, null, null, null);
    }

    /** The text streamed so far led to a tool call rather than being the reply: drop it. */
    public static AgentEvent reset() {
        return status(RESET);
    }

    /** The STATUS text of {@link #reset()}. */
    public static final String RESET = "reset";

    /** Only for streaming: a delta, or a reset of the deltas so far. */
    public boolean streamingOnly() {
        return type == Type.DELTA || (type == Type.STATUS && RESET.equals(text));
    }

    public static AgentEvent text(String text) {
        return new AgentEvent(Type.TEXT, text, null, null, null, null, null, null);
    }

    public static AgentEvent error(String text) {
        return new AgentEvent(Type.ERROR, text, null, null, null, null, null, null);
    }

    public static AgentEvent done(String text) {
        return new AgentEvent(Type.DONE, text, null, null, null, null, null, null);
    }

    public static AgentEvent applied(Applied applied) {
        return new AgentEvent(Type.APPLIED, null, applied, null, null, null, null, null);
    }

    public static AgentEvent question(Question question) {
        return new AgentEvent(
                "confirm".equals(question.type()) ? Type.CONFIRM : Type.QUESTION,
                null,
                null,
                question,
                null,
                null,
                null,
                null);
    }

    public static AgentEvent navigate(Navigation navigation) {
        return new AgentEvent(Type.NAVIGATE, null, null, null, navigation, null, null, null);
    }

    public static AgentEvent handoff(Handoff handoff) {
        return new AgentEvent(Type.HANDOFF, null, null, null, null, handoff, null, null);
    }

    /** A prompt to seek care for a warning sign in what the person wrote (FR-COACH-09). */
    public static AgentEvent alert(MedicalAlert alert) {
        return new AgentEvent(Type.ALERT, null, null, null, null, null, null, alert);
    }
}
