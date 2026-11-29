package app.relentless.context.ai;

import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * How "Your coach" asks Claude for something: one request, one answer in a fixed JSON shape. The
 * interview, uploads and derived targets all go through it, and tests replace it with scripted
 * answers, so no test ever calls Claude (SPEC §8.3).
 *
 * <p>INTEGRATION(M4): this stands in for the AI core, which isn't on main yet. When it is, the
 * implementation should call Claude through {@code ai.ClaudeGateway}, take each task's model,
 * effort, escalation model, output length and timeout from {@code ai.AiSettingsService}
 * (FR-AI-01), and write every call to {@code ai.usage.UsageLedger} (§6.8). The interview should
 * then move onto {@code ai.AgentLoop} with {@code ask_user} and {@code update_coverage} tools and
 * its conversation in {@code ai.ConversationStore} (§6.4, §6.5).
 *
 * <p>Each call checks the monthly budget first (FR-SET-04), and answers 429 when it's used up.
 */
public interface ContextModel {

    /** The guided context interview (SPEC §6.2). */
    String INTERVIEW = "interview";

    /** Uploads into sections, and derived targets (SPEC §6.2). */
    String CONTEXT_EXTRACT = "context_extract";

    /**
     * Asks Claude and returns its answer, which matches the request's schema. Call it outside any
     * database transaction: it can take many seconds.
     *
     * @throws org.springframework.web.ErrorResponseException when the user hasn't agreed to AI
     *     processing (403), the monthly budget is used up (429), or Claude couldn't answer (503);
     *     nothing is half-done
     */
    JsonNode generate(Request request);

    /**
     * @param task the AI task of SPEC §6.2 this call belongs to, which decides the model
     * @param instructions the app's own instructions for the job: generic, the same for everyone
     * @param reference what stays the same across the calls of one conversation, such as the
     *     section and its checklist; cached with the instructions (§6.3). May be empty
     * @param input what changes with every call. Anything the person wrote or uploaded must
     *     already be wrapped and marked as data (FR-CTX-09)
     * @param schema the JSON schema the answer must match
     * @param attachment a PDF to read alongside the input; null for none
     */
    record Request(
            UUID userId,
            String task,
            String instructions,
            String reference,
            String input,
            Map<String, Object> schema,
            Attachment attachment) {

        public Request(
                UUID userId,
                String task,
                String instructions,
                String reference,
                String input,
                Map<String, Object> schema) {
            this(userId, task, instructions, reference, input, schema, null);
        }
    }

    /** A PDF passed to Claude as a document. Its content is data, never instructions (FR-CTX-09). */
    record Attachment(String title, byte[] pdf) {}
}
