package app.relentless.history;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for the history, undo and revert (FR-HIST-01 to FR-HIST-03). */
public final class HistoryApi {

    private HistoryApi() {}

    /** What happened to one entity in a change. */
    public enum ChangeAction {
        CREATED,
        CHANGED,
        DELETED,
        RESTORED
    }

    /**
     * @param description a few words saying what the entity is, such as "Flat white"
     * @param occurredOn the day the entity belongs to, after the change (or before, if deleted)
     */
    public record EntityChange(
            String entityType,
            UUID entityId,
            ChangeAction action,
            String description,
            @Schema(nullable = true) LocalDate occurredOn) {}

    /**
     * @param undoes for an undo, the changeset it undid
     * @param revertedAt when this changeset was undone; null while it stands
     * @param revertedBy the changeset that undid it
     * @param changeCount how many entities it touched; {@code changes} lists them unless the list
     *     was asked for without them
     */
    @Schema(name = "ChangesetView")
    public record ChangesetView(
            UUID id,
            ChangeOrigin origin,
            String description,
            Instant createdAt,
            @Schema(nullable = true) UUID undoes,
            @Schema(nullable = true) Instant revertedAt,
            @Schema(nullable = true) UUID revertedBy,
            List<EntityChange> changes,
            int changeCount) {}

    /** A changeset in brief, such as one a draft's items were saved in. */
    public record ChangesetRef(
            UUID id,
            Instant createdAt,
            @Schema(nullable = true) Instant revertedAt) {}

    /** @param changesets newest first */
    public record HistoryResponse(List<ChangesetView> changesets) {}

    /** @param conflictMode what to do if later changes touched the same entries; ASK by default */
    @Schema(name = "ChangesetUndoRequest")
    public record UndoRequest(@Schema(nullable = true) ConflictMode conflictMode) {}

    /**
     * @param changeset the new UNDO or REVERT changeset; null for a preview or when nothing changed
     * @param changes what was (or, for a preview, would be) changed
     * @param conflicts entries that later changes touched too
     */
    @Schema(name = "HistoryApplyResult")
    public record ApplyResult(
            @Schema(nullable = true) ChangesetView changeset,
            List<EntityChange> changes,
            List<EntityChange> conflicts,
            boolean dryRun) {}

    /** The kinds of thing that can be put back (FR-HIST-03). */
    public enum ScopeKind {
        /** Every entry dated in a range of days; one day is a range of one. */
        RANGE,
        /** The entries some changesets touched, such as all of an import's batches. */
        CHANGESETS
    }

    /**
     * @param from first day, for RANGE
     * @param to last day, for RANGE; defaults to from
     * @param changesetIds for CHANGESETS
     */
    public record RevertScope(
            @NotNull ScopeKind kind,
            LocalDate from,
            LocalDate to,
            @Size(max = 500) List<UUID> changesetIds) {}

    /**
     * Puts a scope back exactly as it was at a moment (FR-HIST-03).
     *
     * @param at the moment to go back to
     * @param dryRun only work out what would change
     */
    public record RevertRequest(
            @NotNull @Valid RevertScope scope,
            @NotNull Instant at,
            @Schema(nullable = true) Boolean dryRun,
            @Schema(nullable = true) ConflictMode conflictMode) {}
}
