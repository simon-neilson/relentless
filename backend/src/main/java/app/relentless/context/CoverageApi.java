package app.relentless.context;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for {@code /api/v1/context/coverage}. */
public final class CoverageApi {

    static final int MAX_NOTE = 500;

    private CoverageApi() {}

    /**
     * @param overallPercent coverage across every section that isn't archived, pooling their items
     *     (so a section with more items counts for more); null when no item counts
     * @param sections in the same order as the sections themselves
     */
    public record CoverageResponse(@Schema(nullable = true) Integer overallPercent, List<SectionCoverage> sections) {}

    /**
     * One section's checklist and how much of it is covered.
     *
     * @param percent 0 to 100, rounded down: how much of the core is covered. Useful items are
     *     optional and don't count, a partly covered item earns half, and items marked not relevant
     *     are left out. Null when no item counts
     * @param coreCovered core items that are covered
     * @param coreTotal core items, leaving out any marked not relevant
     * @param stale the section is active and hasn't changed for longer than its review interval
     *     (FR-CTX-07)
     * @param reviewIntervalDays the shortest review interval that applies: the section type's own,
     *     or that of a covered or partly covered item; null when there is none
     * @param sectionUpdatedAt when the section itself last changed, which staleness is measured from
     * @param items the default items in their usual order, then the user's own as they were added
     */
    public record SectionCoverage(
            UUID sectionId,
            String type,
            String title,
            SectionStatus sectionStatus,
            @Schema(nullable = true) Integer percent,
            int coreCovered,
            int coreTotal,
            boolean stale,
            @Schema(nullable = true) Integer reviewIntervalDays,
            Instant sectionUpdatedAt,
            List<CoverageItem> items) {}

    /**
     * @param key stable within the section
     * @param hint what the item is asking for; empty if the user gave none for an item of their own
     * @param reviewIntervalDays how long the item can go unreviewed once covered; null for none
     * @param note the user's own note on the item; empty if none
     * @param custom the user added it, so it can be removed
     */
    public record CoverageItem(
            String key,
            String label,
            String hint,
            Importance importance,
            @Schema(nullable = true) Integer reviewIntervalDays,
            CoverageStatus status,
            String note,
            boolean custom) {}

    /**
     * Where an item stands. {@code NOT_COVERED} clears the status, and the note with it.
     *
     * @param note optional; leaving it out clears any note
     */
    public record SetCoverageItemRequest(
            @NotNull CoverageStatus status,
            @Size(max = MAX_NOTE) String note) {}

    /** A checklist item of the user's own. */
    public record AddCoverageItemRequest(
            @NotBlank @Size(max = CoverageTemplates.MAX_LABEL)
            String label,

            @Size(max = CoverageTemplates.MAX_HINT) String hint,
            @NotNull Importance importance,
            @Min(1) @Max(CoverageTemplates.MAX_REVIEW_DAYS) Integer reviewIntervalDays) {}
}
