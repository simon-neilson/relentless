package app.relentless.dataset;

import app.relentless.context.CoverageStatus;
import app.relentless.context.Importance;
import app.relentless.context.SectionStatus;
import app.relentless.context.interview.InterviewStatus;
import app.relentless.context.targets.TargetCadence;
import app.relentless.context.targets.TargetComparator;
import app.relentless.context.targets.TargetOrigin;
import app.relentless.user.Sex;
import app.relentless.user.Units;
import app.relentless.user.WeightUnit;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A person's profile, context sections and what their interviews produced, as one file they keep
 * and can load into another account (temporary testing tool, feedback item O3).
 *
 * <p>The shape is versioned. Any change to it, or to a type it contains, raises {@link
 * DataSetMigrations#CURRENT} and adds a step there that turns the previous format into the new one,
 * so files saved earlier still load. {@code ProfileDataSetShapeTest} fails until that's done.
 *
 * @param kind always {@value DataSetMigrations#KIND}, so another JSON file isn't mistaken for one
 * @param sections in display order, each with its checklist, statuses, targets and interviews
 */
public record ProfileDataSet(
        String kind, int formatVersion, Instant exportedAt, DataSetProfile profile, List<DataSetSection> sections) {

    /** The profile, without the email address and password: those belong to the account. */
    public record DataSetProfile(
            @Schema(nullable = true) String preferredName,
            String timezone,
            Units units,
            DayOfWeek weekStart,
            @Schema(nullable = true) LocalDate dob,
            @Schema(nullable = true) Sex sex,
            @Schema(nullable = true) BigDecimal heightCm,

            @Schema(nullable = true, description = "Absent in files made before FR-TRN-49")
            WeightUnit gymWeightUnit,

            @Schema(nullable = true) WeightUnit bodyWeightUnit) {}

    /**
     * One context section. It's matched to the target account's section of the same type.
     *
     * @param ownItems checklist items the person added; the default items come with the type
     * @param coverage where each checklist item stands; items not covered are left out
     * @param targets confirmed targets only
     */
    public record DataSetSection(
            String type,
            String title,
            String bodyMd,
            SectionStatus status,
            @Schema(nullable = true) LocalDate validFrom,
            @Schema(nullable = true) LocalDate validTo,
            List<String> taskScope,
            List<DataSetChecklistItem> ownItems,
            List<DataSetCoverage> coverage,
            List<DataSetTarget> targets,
            List<DataSetInterview> interviews) {}

    public record DataSetChecklistItem(
            String key,
            String label,
            String hint,
            Importance importance,
            @Schema(nullable = true) Integer reviewIntervalDays) {}

    public record DataSetCoverage(String itemKey, CoverageStatus status, String note) {}

    public record DataSetTarget(
            String name,
            String metric,
            TargetComparator comparator,
            BigDecimal value,
            @Schema(nullable = true) BigDecimal valueHigh,
            String unit,
            TargetCadence cadence,
            @Schema(nullable = true) LocalDate validFrom,
            @Schema(nullable = true) LocalDate validTo,
            String rationale,
            TargetOrigin origin) {}

    /**
     * @param id the interview's id in the account it came from, so loading the file twice adds it once
     * @param state the questions, answers and draft, as the interview stores them ({@code
     *     InterviewState}). Its shape is part of the format too.
     */
    public record DataSetInterview(
            UUID id,
            InterviewStatus status,
            @Schema(nullable = true) String focusItemKey,
            @Schema(type = "object") Map<String, Object> state,
            Instant startedAt) {}

    /**
     * What loading a data set did.
     *
     * @param migratedFrom the file's format, when it was older and had to be brought up to date
     * @param notes anything left out, in words
     */
    public record DataSetImportResult(
            int formatVersion,
            @Schema(nullable = true) Integer migratedFrom,
            int sections,
            int ownItems,
            int coverageItems,
            int targets,
            int interviews,
            List<String> notes) {}
}
