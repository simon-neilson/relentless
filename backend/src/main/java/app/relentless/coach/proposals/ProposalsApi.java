package app.relentless.coach.proposals;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Request and response shapes for {@code /api/v1/context/proposals} (FR-CTX-08). The names start
 * with ContextEdit because OpenAPI schemas are named by simple class name, and drafts already has a
 * Proposal.
 */
public final class ProposalsApi {

    private ProposalsApi() {}

    public enum ContextEditStatus {
        /** Waiting for the user. */
        PENDING,
        ACCEPTED,
        REJECTED,
        /** A newer proposal for the same section replaced it. */
        SUPERSEDED
    }

    /**
     * A change the coach suggests to a context section.
     *
     * @param baseVersion the section's version the change was written against
     * @param currentVersion the section's version now; if it has moved on, accepting answers 409
     * @param currentBodyMd the section's text now, to show the change against, line by line (D23)
     * @param proposedBodyMd the whole new text the coach suggests
     * @param sourceOutputId the briefing, review or answer it was proposed in
     */
    public record ContextEdit(
            UUID id,
            UUID sectionId,
            String sectionType,
            String sectionTitle,
            int baseVersion,
            int currentVersion,
            String currentBodyMd,
            String proposedBodyMd,
            String reason,
            ContextEditStatus status,
            @Schema(nullable = true) UUID sourceOutputId,
            Instant createdAt,
            @Schema(nullable = true) Instant decidedAt) {}

    public record ContextEditsResponse(List<ContextEdit> proposals) {}

    /**
     * Accepts a proposal.
     *
     * @param bodyMd the text to save instead of the proposal's, for accepting only some of its changes
     *     (FR-CTX-10); the proposal's text if left out
     */
    public record AcceptEditRequest(@Size(max = 20_000) String bodyMd) {}
}
