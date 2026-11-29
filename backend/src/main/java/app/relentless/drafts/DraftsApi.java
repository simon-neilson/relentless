package app.relentless.drafts;

import app.relentless.history.HistoryApi;
import app.relentless.logging.EntriesApi.EntryInput;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for {@code /api/v1/drafts} (SPEC §3, FR-BACK-03, FR-BACK-06). */
public final class DraftsApi {

    private DraftsApi() {}

    /**
     * @param entry the entry as it would be logged; its occurredOn is the day it goes on
     * @param sourceRef where it came from in an import, so re-running the import skips it
     * @param note why it was proposed, such as the assumption behind it
     */
    public record DraftItemView(
            UUID id,
            DraftItemStatus status,
            EntryInput entry,
            @Schema(nullable = true) String sourceRef,
            @Schema(nullable = true) String note,
            @Schema(nullable = true) UUID committedEntryId) {}

    /**
     * One day of a draft, reviewed on its own.
     *
     * @param kcal food energy of the included items
     * @param committed every item on the day is saved or left out
     */
    public record DraftDay(LocalDate date, BigDecimal kcal, boolean committed, List<DraftItemView> items) {}

    /** Something proposed with the draft, such as an Events context entry for the trip (FR-BACK-05). */
    @Schema(name = "DraftProposal")
    public record Proposal(
            UUID id,
            ProposalKind kind,
            String title,
            String body,
            @Schema(nullable = true) LocalDate validFrom,
            @Schema(nullable = true) LocalDate validTo,
            ProposalStatus status) {}

    @Schema(name = "DraftProposalKind")
    public enum ProposalKind {
        CONTEXT_EVENT
    }

    @Schema(name = "DraftProposalStatus")
    public enum ProposalStatus {
        PROPOSED,
        ACCEPTED,
        REJECTED
    }

    /**
     * @param changesets the changesets its saved items went into, oldest first, so the whole batch can be undone
     *     or put back together (FR-HIST-02, FR-HIST-03)
     */
    public record DraftView(
            UUID id,
            DraftOrigin origin,
            DraftStatus status,
            String title,
            Instant createdAt,
            @Schema(nullable = true) UUID conversationId,
            @Schema(nullable = true) UUID importJobId,
            List<DraftDay> days,
            List<Proposal> proposals,
            List<HistoryApi.ChangesetRef> changesets) {}

    /** @param days how many days it covers */
    public record DraftSummary(
            UUID id, DraftOrigin origin, DraftStatus status, String title, Instant createdAt, int days, int items) {}

    public record DraftsResponse(List<DraftSummary> drafts) {}

    @Schema(name = "DraftItemOperation")
    public enum ItemOperation {
        ADD,
        UPDATE,
        REMOVE,
        EXCLUDE,
        INCLUDE
    }

    /**
     * One change to a draft's items.
     *
     * @param id the item, for everything but ADD
     * @param entry the new or changed entry, for ADD and UPDATE
     */
    @Schema(name = "DraftItemChange")
    public record ItemChange(
            @NotNull ItemOperation op,
            @Schema(nullable = true) UUID id,
            @Schema(nullable = true) @Valid EntryInput entry,
            @Schema(nullable = true) @Size(max = 500) String note) {}

    /**
     * @param proposalDecisions accept or reject proposals by id
     */
    @Schema(name = "UpdateDraftRequest")
    public record UpdateDraftRequest(
            @Schema(nullable = true) @Size(min = 1, max = 200)
            String title,

            @Schema(nullable = true) @Size(max = 500) List<@Valid @NotNull ItemChange> items,
            @Schema(nullable = true) @Size(max = 20) List<@Valid @NotNull ProposalDecision> proposalDecisions) {}

    @Schema(name = "DraftProposalDecision")
    public record ProposalDecision(
            @NotNull UUID id, @NotNull ProposalStatus status) {}

    /** @param dates the days to save; all of them when left out */
    @Schema(name = "DraftCommitRequest")
    public record CommitRequest(
            @Schema(nullable = true) @Size(max = 400) List<LocalDate> dates) {}
}
