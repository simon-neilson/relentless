package app.relentless.ai;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** Request and response shapes for {@code /api/v1/conversations} (SPEC §8.5). */
public final class ConversationsApi {

    static final int MAX_TEXT = 8000;

    private ConversationsApi() {}

    /**
     * @param task an AI task key, such as {@code assistant} or {@code backfill}
     * @param fresh start a new conversation even if the day's is open
     */
    @Schema(name = "ConversationStartRequest")
    public record StartRequest(
            @NotBlank @Size(max = 40) String task,
            @Schema(nullable = true) Boolean fresh) {}

    /**
     * Something the person typed or said (§4.16). Voice is recognised on the phone; only the text
     * comes here (FR-NLI-07).
     *
     * @param screen what's on screen, so "add a latte" goes to the day being viewed (FR-NLI-04)
     * @param clientId made on the phone, so a message queued offline and sent twice runs once
     *     (NFR-UX-06, NFR-REL-01)
     * @param saidAt when it was written, for a message queued offline: it's logged at that time
     */
    @Schema(name = "ConversationMessageRequest")
    public record MessageRequest(
            @NotBlank @Size(max = MAX_TEXT) String text,
            JsonNode screen,
            @Schema(nullable = true) java.util.UUID clientId,
            @Schema(nullable = true) java.time.Instant saidAt) {

        public MessageRequest(String text, JsonNode screen) {
            this(text, screen, null, null);
        }
    }

    /**
     * The answer to a question, or to a confirmation.
     *
     * @param value the answer: a string, number, list or object as the question's type asks
     * @param skipped the person skipped the question
     * @param confirmed for a confirmation, whether they confirmed
     */
    @Schema(name = "ConversationAnswerRequest")
    public record AnswerRequest(
            @NotBlank @Size(max = 100) String toolUseId,
            JsonNode value,
            @Schema(nullable = true) Boolean skipped,
            @Schema(nullable = true) Boolean confirmed) {}

    /**
     * What came of a message or an answer, for clients that don't read the event stream.
     *
     * @param status ACTIVE, or WAITING when a question needs an answer
     */
    @Schema(name = "ConversationTurnResult")
    public record TurnResult(UUID conversationId, String status, List<AgentEvent> events) {}

    /**
     * @param from {@code person} or {@code coach}
     * @param conversationId the conversation it was said in: the day's chat spans several
     * @param task that conversation's task: {@code assistant}, {@code photo} or {@code backfill}
     * @param failed what the person said in a turn that got no reply, or the note saying so. It
     *     can be sent again or removed (DELETE /conversations/{conversationId}/failure).
     */
    @Schema(name = "ConversationChatMessage")
    public record ChatMessage(
            int seq,
            String from,
            @Schema(nullable = true) String text,
            List<AgentEvent> events,
            Instant at,
            UUID conversationId,
            String task,
            boolean failed) {}

    /** @param pendingQuestion the question waiting for an answer, if any */
    @Schema(name = "ConversationView")
    public record ConversationView(
            UUID id,
            String task,
            String status,
            @Schema(nullable = true) LocalDate day,
            @Schema(nullable = true) AgentEvent.Question pendingQuestion,
            List<ChatMessage> messages) {}
}
